package io.github.huahill.flowkit.failover.redis;

import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.Lease;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.LoadResult;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.LoadStatus;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.SessionLeaseTimeoutException;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.SessionStoreUnavailableException;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope.SessionSnapshot;
import io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Standard Jakarta Servlet {@link HttpFilter} providing fenced Redis session failover for Vaadin
 * Flow applications.
 *
 * <p>Static assets ({@code /VAADIN/**}, {@code /*&#47;VAADIN/**}, {@code /aura/**}, icons,
 * actuator, and configured bypass paths) bypass the Redis session lock completely. Matching
 * traffic is delegated to the configured {@link SessionScopeMatcher}, allowing standalone
 * frontend, admin-only, or isolated coexisting admin + frontend modes.</p>
 */
public final class FlowSessionFailoverFilter extends HttpFilter {

    /**
     * Runs after {@link PublicPathPrefixFilter#FILTER_ORDER} so {@code Set-Cookie} paths are
     * rewritten to the public prefix, and before security ({@code -100}).
     */
    public static final int FILTER_ORDER = PublicPathPrefixFilter.FILTER_ORDER + 9;

    private static final Logger LOG = LoggerFactory.getLogger(FlowSessionFailoverFilter.class);
    private static final String ALREADY_FILTERED_ATTR = FlowSessionFailoverFilter.class.getName() + ".FILTERED";

    private final SessionFailoverProperties properties;
    private final FencedRedisSessionRepository repository;
    private final SessionScopeMatcher scopeMatcher;
    private volatile ServletContext configuredServletContext;

    public FlowSessionFailoverFilter(SessionFailoverProperties properties,
                                     FencedRedisSessionRepository repository,
                                     SessionScopeMatcher scopeMatcher) {
        this.properties = Objects.requireNonNull(properties, "properties");
        this.repository = repository;
        this.scopeMatcher = Objects.requireNonNull(scopeMatcher, "scopeMatcher");
    }

    /** Optional {@link ServletContext} override for unit tests invoking the filter outside a servlet container. */
    public void setServletContext(ServletContext servletContext) {
        this.configuredServletContext = servletContext;
    }

    @Override
    protected void doFilter(HttpServletRequest request,
                            HttpServletResponse response,
                            FilterChain filterChain) throws ServletException, IOException {
        if (Boolean.TRUE.equals(request.getAttribute(ALREADY_FILTERED_ATTR))) {
            filterChain.doFilter(request, response);
            return;
        }
        request.setAttribute(ALREADY_FILTERED_ATTR, Boolean.TRUE);
        try {
            doFilterOnce(request, response, filterChain);
        } finally {
            request.removeAttribute(ALREADY_FILTERED_ATTR);
        }
    }

    private void doFilterOnce(HttpServletRequest request,
                              HttpServletResponse response,
                              FilterChain filterChain) throws ServletException, IOException {
        if (!properties.isEnabled() || repository == null) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = requestPath(request);
        if (shouldBypass(path, properties.getBypassPaths())) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<SessionScope> matched = scopeMatcher.match(request, path);
        if (matched.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }
        SessionScope scope = matched.get();
        String cookieSessionId = SessionScopeMatchers.readCookie(request, scope.cookieName());

        if (cookieSessionId != null && !scope.ownsSessionId(cookieSessionId)) {
            if (scope.passthroughForeignSessions()) {
                filterChain.doFilter(request, response);
                return;
            }
            cookieSessionId = null;
        }

        if (cookieSessionId == null && !scope.allowCreate()) {
            filterChain.doFilter(request, response);
            return;
        }

        String targetSessionId = cookieSessionId != null ? cookieSessionId : scope.newSessionId();
        boolean requestedExisting = cookieSessionId != null;

        Lease lease;
        LoadResult loadResult;
        try {
            lease = repository.acquireLease(scope.keyNamespace(), targetSessionId);
            loadResult = requestedExisting
                    ? repository.load(scope.keyNamespace(), targetSessionId)
                    : LoadResult.missing();
        } catch (SessionLeaseTimeoutException | SessionStoreUnavailableException unavailable) {
            LOG.warn("FlowKit session failover unavailable for {} (scope={}): {}",
                    path, scope.name(), unavailable.getMessage());
            writeServiceUnavailable(response);
            return;
        }

        var responseWrapper = new BufferingResponseWrapper(response);
        var requestWrapper = new FencedSessionRequestWrapper(
                request,
                responseWrapper,
                resolveServletContext(request),
                scope,
                targetSessionId,
                loadResult,
                (int) properties.getSessionTtl().toSeconds());

        boolean finishedNormally = false;
        try {
            filterChain.doFilter(requestWrapper, responseWrapper);
            finishedNormally = true;
        } finally {
            commitAndRelease(lease, scope, loadResult, requestWrapper, responseWrapper, response, finishedNormally);
        }
    }

    private ServletContext resolveServletContext(HttpServletRequest request) {
        if (configuredServletContext != null) {
            return configuredServletContext;
        }
        if (getFilterConfig() != null && getFilterConfig().getServletContext() != null) {
            return getFilterConfig().getServletContext();
        }
        return request.getServletContext();
    }

    private void commitAndRelease(Lease lease,
                                  SessionScope scope,
                                  LoadResult loadResult,
                                  FencedSessionRequestWrapper requestWrapper,
                                  BufferingResponseWrapper responseWrapper,
                                  HttpServletResponse rawResponse,
                                  boolean finishedNormally) throws IOException {
        try {
            FencedRedisHttpSession activeSession = requestWrapper.activeSession();
            if (!finishedNormally) {
                repository.releaseOnly(lease);
                return;
            }
            if (activeSession != null && activeSession.isInvalidated()) {
                repository.deleteAndRelease(lease);
                expireSessionCookie(requestWrapper, responseWrapper, scope);
                responseWrapper.copyBodyToResponse();
                return;
            }
            if (activeSession != null) {
                boolean saved = repository.saveAndRelease(lease, activeSession.snapshot());
                if (!saved) {
                    responseWrapper.resetBuffer();
                    writeServiceUnavailable(rawResponse);
                    return;
                }
                responseWrapper.copyBodyToResponse();
                return;
            }
            if (loadResult.status() == LoadStatus.INCOMPATIBLE) {
                repository.deleteAndRelease(lease);
            } else {
                repository.releaseOnly(lease);
            }
            responseWrapper.copyBodyToResponse();
        } catch (SessionStoreUnavailableException unavailable) {
            LOG.warn("Failed to commit session {} to Redis: {}", lease.sessionId(), unavailable.getMessage());
            responseWrapper.resetBuffer();
            writeServiceUnavailable(rawResponse);
        } catch (IOException serializationFailure) {
            LOG.error("Failed to serialize session {} for failover", lease.sessionId(), serializationFailure);
            try {
                repository.releaseOnly(lease);
            } catch (RuntimeException ignored) {
                // Best-effort lease release on serialization failure.
            }
            responseWrapper.resetBuffer();
            writeServiceUnavailable(rawResponse);
        }
    }

    static boolean shouldBypass(String path, List<String> additionalBypassPaths) {
        if (path.startsWith("/actuator/") || path.equals("/actuator")
                || path.startsWith("/VAADIN/")
                || path.contains("/VAADIN/")
                || path.startsWith("/aura/")
                || path.startsWith("/images/")
                || path.startsWith("/icons/")
                || path.equals("/favicon.ico")
                || path.equals("/sw.js")
                || path.equals("/manifest.webmanifest")) {
            return true;
        }
        if (additionalBypassPaths != null) {
            for (String pattern : additionalBypassPaths) {
                if (pattern != null && !pattern.isBlank() && PathPatternMatcher.match(pattern, path)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String requestPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        return contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)
                ? uri.substring(contextPath.length())
                : uri;
    }

    private static void expireSessionCookie(HttpServletRequest request,
                                            HttpServletResponse response,
                                            SessionScope scope) {
        String header = scope.cookieName() + "=; Path=" + scope.cookiePath() + "; Max-Age=0; HttpOnly";
        if (request.isSecure()) {
            header = header + "; Secure";
        }
        response.addHeader("Set-Cookie", header);
    }

    private static void writeServiceUnavailable(HttpServletResponse response) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.reset();
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("Session failover store unavailable");
    }

    private static final class FencedSessionRequestWrapper extends HttpServletRequestWrapper {
        private final HttpServletResponse response;
        private final ServletContext servletContext;
        private final SessionScope scope;
        private final String leasedSessionId;
        private final int maxInactiveSeconds;
        private FencedRedisHttpSession session;
        private boolean cookieWritten;

        FencedSessionRequestWrapper(HttpServletRequest request,
                                    HttpServletResponse response,
                                    ServletContext servletContext,
                                    SessionScope scope,
                                    String leasedSessionId,
                                    LoadResult loadResult,
                                    int maxInactiveSeconds) {
            super(request);
            this.response = response;
            this.servletContext = servletContext;
            this.scope = scope;
            this.leasedSessionId = leasedSessionId;
            this.maxInactiveSeconds = maxInactiveSeconds;
            if (loadResult.status() == LoadStatus.LOADED) {
                this.session = FencedRedisHttpSession.restored(servletContext, loadResult.snapshot());
            }
        }

        FencedRedisHttpSession activeSession() {
            return session;
        }

        @Override
        public HttpSession getSession(boolean create) {
            if (session != null && !session.isInvalidated()) {
                return session;
            }
            if (!create || !scope.allowCreate()) {
                return null;
            }
            session = FencedRedisHttpSession.fresh(servletContext, leasedSessionId, maxInactiveSeconds);
            writeSessionCookieIfNeeded();
            return session;
        }

        @Override
        public HttpSession getSession() {
            return getSession(true);
        }

        @Override
        public String getRequestedSessionId() {
            return leasedSessionId;
        }

        @Override
        public boolean isRequestedSessionIdValid() {
            return session != null && !session.isInvalidated();
        }

        @Override
        public boolean isRequestedSessionIdFromCookie() {
            return true;
        }

        @Override
        public String changeSessionId() {
            // Keep the leased session ID stable for the duration of the fenced request.
            return leasedSessionId;
        }

        private void writeSessionCookieIfNeeded() {
            if (cookieWritten) {
                return;
            }
            cookieWritten = true;
            String header = scope.cookieName() + "=" + leasedSessionId
                    + "; Path=" + scope.cookiePath() + "; HttpOnly";
            if (isSecure()) {
                header = header + "; Secure";
            }
            response.addHeader("Set-Cookie", header);
        }
    }

    static final class FencedRedisHttpSession implements HttpSession {
        private final ServletContext servletContext;
        private final String id;
        private final long creationTime;
        private final boolean newlyCreated;
        private final Map<String, Object> attributes;
        private volatile long lastAccessedTime;
        private volatile int maxInactiveInterval;
        private volatile boolean invalidated;

        private FencedRedisHttpSession(ServletContext servletContext,
                                       String id,
                                       long creationTime,
                                       long lastAccessedTime,
                                       int maxInactiveInterval,
                                       boolean newlyCreated,
                                       Map<String, Object> attributes) {
            this.servletContext = servletContext;
            this.id = id;
            this.creationTime = creationTime;
            this.lastAccessedTime = lastAccessedTime;
            this.maxInactiveInterval = maxInactiveInterval;
            this.newlyCreated = newlyCreated;
            this.attributes = Collections.synchronizedMap(new LinkedHashMap<>(attributes));
        }

        static FencedRedisHttpSession fresh(ServletContext servletContext, String id, int maxInactiveSeconds) {
            long now = System.currentTimeMillis();
            return new FencedRedisHttpSession(servletContext, id, now, now, maxInactiveSeconds, true, Map.of());
        }

        static FencedRedisHttpSession restored(ServletContext servletContext, SessionSnapshot snapshot) {
            return new FencedRedisHttpSession(
                    servletContext,
                    snapshot.id(),
                    snapshot.creationTime(),
                    System.currentTimeMillis(),
                    snapshot.maxInactiveIntervalSeconds(),
                    false,
                    snapshot.attributes());
        }

        boolean isInvalidated() {
            return invalidated;
        }

        SessionSnapshot snapshot() {
            Map<String, Object> copy;
            synchronized (attributes) {
                copy = new LinkedHashMap<>(attributes);
            }
            return new SessionSnapshot(id, creationTime, System.currentTimeMillis(), maxInactiveInterval, copy);
        }

        @Override
        public long getCreationTime() {
            checkValid();
            return creationTime;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public long getLastAccessedTime() {
            checkValid();
            return lastAccessedTime;
        }

        @Override
        public ServletContext getServletContext() {
            return servletContext;
        }

        @Override
        public void setMaxInactiveInterval(int interval) {
            this.maxInactiveInterval = interval;
        }

        @Override
        public int getMaxInactiveInterval() {
            return maxInactiveInterval;
        }

        @Override
        public Object getAttribute(String name) {
            checkValid();
            return attributes.get(name);
        }

        @Override
        public Enumeration<String> getAttributeNames() {
            checkValid();
            synchronized (attributes) {
                return Collections.enumeration(new java.util.ArrayList<>(attributes.keySet()));
            }
        }

        @Override
        public void setAttribute(String name, Object value) {
            checkValid();
            if (value == null) {
                removeAttribute(name);
                return;
            }
            Object previous = attributes.put(name, value);
            if (previous != value && previous instanceof HttpSessionBindingListener oldListener) {
                oldListener.valueUnbound(new HttpSessionBindingEvent(this, name, previous));
            }
            if (value != previous && value instanceof HttpSessionBindingListener newListener) {
                newListener.valueBound(new HttpSessionBindingEvent(this, name, value));
            }
        }

        @Override
        public void removeAttribute(String name) {
            checkValid();
            Object removed = attributes.remove(name);
            if (removed instanceof HttpSessionBindingListener listener) {
                listener.valueUnbound(new HttpSessionBindingEvent(this, name, removed));
            }
        }

        @Override
        public void invalidate() {
            checkValid();
            Map<String, Object> snapshot;
            synchronized (attributes) {
                snapshot = new LinkedHashMap<>(attributes);
                attributes.clear();
            }
            invalidated = true;
            for (var entry : snapshot.entrySet()) {
                if (entry.getValue() instanceof HttpSessionBindingListener listener) {
                    listener.valueUnbound(new HttpSessionBindingEvent(this, entry.getKey(), entry.getValue()));
                }
            }
        }

        @Override
        public boolean isNew() {
            checkValid();
            return newlyCreated;
        }

        private void checkValid() {
            if (invalidated) {
                throw new IllegalStateException("Session already invalidated: " + id);
            }
        }
    }

    private static final class BufferingResponseWrapper extends HttpServletResponseWrapper {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream(1024);
        private ServletOutputStream outputStream;
        private PrintWriter writer;
        private Integer contentLength;

        BufferingResponseWrapper(HttpServletResponse response) {
            super(response);
        }

        @Override
        public ServletOutputStream getOutputStream() {
            if (writer != null) {
                throw new IllegalStateException("getWriter() has already been called for this response");
            }
            if (outputStream == null) {
                outputStream = new ServletOutputStream() {
                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setWriteListener(WriteListener writeListener) {
                        // Synchronous buffered stream.
                    }

                    @Override
                    public void write(int b) {
                        buffer.write(b);
                    }

                    @Override
                    public void write(byte[] b, int off, int len) {
                        buffer.write(b, off, len);
                    }
                };
            }
            return outputStream;
        }

        @Override
        public PrintWriter getWriter() {
            if (outputStream != null) {
                throw new IllegalStateException("getOutputStream() has already been called for this response");
            }
            if (writer == null) {
                String encoding = getCharacterEncoding();
                Charset charset = (encoding == null || encoding.isBlank())
                        ? StandardCharsets.ISO_8859_1
                        : Charset.forName(encoding);
                writer = new PrintWriter(new OutputStreamWriter(buffer, charset));
            }
            return writer;
        }

        @Override
        public void flushBuffer() {
            if (writer != null) {
                writer.flush();
            }
        }

        @Override
        public void resetBuffer() {
            if (writer != null) {
                writer.flush();
            }
            buffer.reset();
        }

        @Override
        public void reset() {
            super.reset();
            resetBuffer();
            contentLength = null;
        }

        @Override
        public void setContentLength(int len) {
            this.contentLength = len;
        }

        @Override
        public void setContentLengthLong(long len) {
            if (len <= Integer.MAX_VALUE) {
                this.contentLength = (int) len;
            }
        }

        void copyBodyToResponse() throws IOException {
            if (writer != null) {
                writer.flush();
            }
            byte[] body = buffer.toByteArray();
            if (body.length > 0) {
                HttpServletResponse raw = (HttpServletResponse) getResponse();
                if (!raw.isCommitted()) {
                    raw.setContentLength(contentLength != null ? contentLength : body.length);
                }
                raw.getOutputStream().write(body);
                raw.getOutputStream().flush();
            }
            buffer.reset();
        }
    }
}
