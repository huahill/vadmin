package io.github.huahill.flowkit.runtime.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;

/**
 * Rewrites outbound redirects and root-scoped cookies for a gateway that strips a public
 * path prefix before the servlet container receives the request.
 *
 * <p>Setting a servlet {@code context-path} would make the application expect that prefix on
 * an already-stripped request path. Instead, this standard Jakarta {@link HttpFilter} runs
 * immediately after forwarded-header handling and before security/session failover, turning
 * same-host redirects and root-scoped cookies into paths under the public prefix. When no
 * prefix is active, responses pass through unwrapped and unchanged.</p>
 */
public final class PublicPathPrefixFilter extends HttpFilter {

    /**
     * Immediately after forwarded-header processing ({@code Integer.MIN_VALUE}) and well before
     * security ({@code -100}) and session failover ({@code Integer.MIN_VALUE + 10}).
     */
    public static final int FILTER_ORDER = Integer.MIN_VALUE + 1;

    private static final String ALREADY_FILTERED_ATTR = PublicPathPrefixFilter.class.getName() + ".FILTERED";

    private final boolean enabled;
    private final String staticPrefix;
    private final String headerName;
    private final boolean rewriteRedirects;
    private final boolean rewriteCookies;

    public PublicPathPrefixFilter(String prefix) {
        this(true, prefix, "", true, true);
    }

    public PublicPathPrefixFilter(PublicPathPrefixProperties properties) {
        this(
                Objects.requireNonNull(properties, "properties").isEnabled(),
                properties.getPath(),
                properties.getHeaderName(),
                properties.isRewriteRedirects(),
                properties.isRewriteCookies());
    }

    public PublicPathPrefixFilter(boolean enabled,
                                  String prefix,
                                  String headerName,
                                  boolean rewriteRedirects,
                                  boolean rewriteCookies) {
        this.enabled = enabled;
        this.staticPrefix = this.enabled ? normalize(prefix) : "";
        this.headerName = headerName == null ? "" : headerName.trim();
        this.rewriteRedirects = rewriteRedirects;
        this.rewriteCookies = rewriteCookies;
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
            if (!enabled) {
                filterChain.doFilter(request, response);
                return;
            }
            String effectivePrefix = resolvePrefix(request);
            if (effectivePrefix.isEmpty()) {
                filterChain.doFilter(request, response);
                return;
            }
            filterChain.doFilter(request,
                    new PrefixingResponse(request, response, effectivePrefix, rewriteRedirects, rewriteCookies));
        } finally {
            request.removeAttribute(ALREADY_FILTERED_ATTR);
        }
    }

    private String resolvePrefix(HttpServletRequest request) {
        if (!headerName.isEmpty()) {
            String headerValue = request.getHeader(headerName);
            if (headerValue != null && !headerValue.isBlank()) {
                int comma = headerValue.indexOf(',');
                String first = comma >= 0 ? headerValue.substring(0, comma) : headerValue;
                try {
                    String normalized = normalize(first);
                    if (!normalized.isEmpty()) {
                        return normalized;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Reject malformed header values instead of emitting unsafe redirect/cookie paths.
                }
            }
        }
        return staticPrefix;
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String value = raw.trim();
        if (value.indexOf('\\') >= 0 || value.indexOf('?') >= 0 || value.indexOf('#') >= 0
                || value.indexOf(' ') >= 0 || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
                || value.contains("://")) {
            throw invalidPrefix(raw);
        }
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        while (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if ("/".equals(value) || value.contains("//") || value.contains("/./") || value.contains("/../")
                || value.endsWith("/..") || value.endsWith("/.")) {
            throw invalidPrefix(raw);
        }
        return value;
    }

    public static String rewriteLocation(String location, HttpServletRequest request, String prefix) {
        if (location == null || prefix.isEmpty()) {
            return location;
        }
        String trimmed = location.trim();
        if (trimmed.isEmpty()) {
            return location;
        }
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return prefixPath(trimmed, prefix);
        }
        if (!trimmed.contains("://") && !trimmed.startsWith("//")) {
            return location;
        }
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            return location;
        }
        if (!samePublicHost(uri, request)) {
            return location;
        }
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        String rewritten = prefixPath(path, prefix);
        if (uri.getRawQuery() != null) {
            rewritten = rewritten + "?" + uri.getRawQuery();
        }
        if (uri.getRawFragment() != null) {
            rewritten = rewritten + "#" + uri.getRawFragment();
        }
        return rewritten;
    }

    public static String rewriteSetCookie(String header, String prefix) {
        if (header == null || prefix.isEmpty()) {
            return header;
        }
        String[] parts = header.split(";", -1);
        StringBuilder rewritten = new StringBuilder();
        for (int index = 0; index < parts.length; index++) {
            if (index > 0) {
                rewritten.append(';');
            }
            rewritten.append(rewriteCookiePath(parts[index], prefix));
        }
        return rewritten.toString();
    }

    private static String prefixPath(String pathAndSuffix, String prefix) {
        int suffixAt = indexOfQueryOrFragment(pathAndSuffix);
        String path = suffixAt < 0 ? pathAndSuffix : pathAndSuffix.substring(0, suffixAt);
        String suffix = suffixAt < 0 ? "" : pathAndSuffix.substring(suffixAt);
        if (path.equals(prefix) || path.startsWith(prefix + "/")) {
            return pathAndSuffix;
        }
        if (path.isEmpty()) {
            path = "/";
        }
        return prefix + path + suffix;
    }

    private static boolean samePublicHost(URI uri, HttpServletRequest request) {
        String host = uri.getHost();
        if (host == null || !host.equalsIgnoreCase(request.getServerName())) {
            return false;
        }
        if (uri.getScheme() == null) {
            return true;
        }
        return effectivePort(uri) == request.getServerPort();
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        if ("https".equalsIgnoreCase(uri.getScheme())) {
            return 443;
        }
        return 80;
    }

    private static String rewriteCookiePath(String part, String prefix) {
        int equals = part.indexOf('=');
        if (equals < 0) {
            return part;
        }
        String name = part.substring(0, equals).trim();
        if (!"Path".equalsIgnoreCase(name) || !"/".equals(part.substring(equals + 1).trim())) {
            return part;
        }
        int nameStart = indexOfIgnoreCase(part, name);
        return part.substring(0, nameStart) + "Path=" + prefix;
    }

    private static int indexOfQueryOrFragment(String value) {
        int query = value.indexOf('?');
        int fragment = value.indexOf('#');
        if (query < 0) {
            return fragment;
        }
        if (fragment < 0) {
            return query;
        }
        return Math.min(query, fragment);
    }

    private static int indexOfIgnoreCase(String value, String needle) {
        return value.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
    }

    private static IllegalArgumentException invalidPrefix(String raw) {
        return new IllegalArgumentException(
                "flowkit.web.public-path-prefix.path must be one absolute path prefix, but was: " + raw);
    }

    private static final class PrefixingResponse extends HttpServletResponseWrapper {

        private final HttpServletRequest request;
        private final String prefix;
        private final boolean rewriteRedirects;
        private final boolean rewriteCookies;

        private PrefixingResponse(HttpServletRequest request,
                                  HttpServletResponse response,
                                  String prefix,
                                  boolean rewriteRedirects,
                                  boolean rewriteCookies) {
            super(response);
            this.request = request;
            this.prefix = prefix;
            this.rewriteRedirects = rewriteRedirects;
            this.rewriteCookies = rewriteCookies;
        }

        @Override
        public void sendRedirect(String location) throws IOException {
            sendRedirect(location, SC_FOUND, true);
        }

        @Override
        public void sendRedirect(String location, int sc) throws IOException {
            sendRedirect(location, sc, true);
        }

        @Override
        public void sendRedirect(String location, boolean clearBuffer) throws IOException {
            sendRedirect(location, SC_FOUND, clearBuffer);
        }

        @Override
        public void sendRedirect(String location, int sc, boolean clearBuffer) throws IOException {
            if (clearBuffer) {
                resetBuffer();
            }
            setStatus(sc);
            setHeader("Location", location);
            flushBuffer();
        }

        @Override
        public void setHeader(String name, String value) {
            super.setHeader(name, rewriteHeader(name, value));
        }

        @Override
        public void addHeader(String name, String value) {
            super.addHeader(name, rewriteHeader(name, value));
        }

        @Override
        public void addCookie(Cookie cookie) {
            if (rewriteCookies && cookie != null && (cookie.getPath() == null || "/".equals(cookie.getPath()))) {
                Cookie scoped = (Cookie) cookie.clone();
                scoped.setPath(prefix);
                super.addCookie(scoped);
                return;
            }
            super.addCookie(cookie);
        }

        private String rewriteHeader(String name, String value) {
            if (name == null || value == null) {
                return value;
            }
            if (rewriteRedirects && "Location".equalsIgnoreCase(name)) {
                return rewriteLocation(value, request, prefix);
            }
            if (rewriteCookies && "Set-Cookie".equalsIgnoreCase(name)) {
                return rewriteSetCookie(value, prefix);
            }
            return value;
        }
    }
}
