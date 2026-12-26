package io.github.huahill.flowkit.failover.redis;

import io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter;
import io.github.huahill.flowkit.runtime.web.PublicPathPrefixProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.util.AntPathMatcher;

/**
 * Built-in {@link SessionScopeMatcher} factories covering all deployment modes
 * ({@code ALL}, {@code FRONTEND_ONLY}, {@code ADMIN_ONLY}, and {@code COEXIST}).
 *
 * <p>Handles Vaadin 25 {@code v-r=init&location=...} bootstrap requests on shared servlet roots,
 * strips configured reverse-proxy public path prefixes from {@code Referer} headers before pattern
 * matching, and disambiguates Vaadin UIDL/heartbeat/push callbacks in {@code COEXIST} mode
 * including {@code no-referrer} embedded frontends.</p>
 */
public final class SessionScopeMatchers {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private SessionScopeMatchers() {
    }

    public static SessionScopeMatcher fromProperties(SessionFailoverProperties properties) {
        return fromProperties(properties, "");
    }

    public static SessionScopeMatcher fromProperties(SessionFailoverProperties properties,
                                                     PublicPathPrefixProperties publicPathPrefix) {
        Objects.requireNonNull(properties, "properties");
        Function<HttpServletRequest, String> prefixResolver = prefixResolver(publicPathPrefix);
        return buildFromProperties(properties, prefixResolver);
    }

    public static SessionScopeMatcher fromProperties(SessionFailoverProperties properties,
                                                     String publicPathPrefix) {
        Objects.requireNonNull(properties, "properties");
        String normalized = normalizePrefix(publicPathPrefix);
        return buildFromProperties(properties, request -> normalized);
    }

    private static SessionScopeMatcher buildFromProperties(SessionFailoverProperties properties,
                                                           Function<HttpServletRequest, String> prefixResolver) {
        return switch (properties.getMode()) {
            case ALL -> all(properties.getDefaultScope().toSessionScope(true));
            case FRONTEND_ONLY -> scoped(
                    properties.getFrontend().getPathPatterns(),
                    properties.getFrontend().toSessionScope(true),
                    prefixResolver);
            case ADMIN_ONLY -> scoped(
                    properties.getAdmin().getPathPatterns(),
                    properties.getAdmin().toSessionScope(true),
                    prefixResolver);
            case COEXIST -> coexist(
                    properties.getFrontend().getPathPatterns(),
                    properties.getFrontend().toSessionScope(true),
                    properties.getAdmin().getPathPatterns(),
                    properties.getAdmin().toSessionScope(true),
                    prefixResolver,
                    properties.isPreferFrontendOnNoRefererCallback());
        };
    }

    /** Matches every non-bypassed request under a single scope. */
    public static SessionScopeMatcher all(SessionScope scope) {
        Objects.requireNonNull(scope, "scope");
        return (request, path) -> Optional.of(scope);
    }

    /**
     * Matches requests whose logical path (including Vaadin {@code v-r=init&location=...}) matches
     * {@code pathPatterns}, OR Vaadin callbacks that already carry a valid failover cookie for
     * {@code scope}.
     */
    public static SessionScopeMatcher scoped(List<String> pathPatterns, SessionScope scope) {
        return scoped(pathPatterns, scope, "");
    }

    public static SessionScopeMatcher scoped(List<String> pathPatterns,
                                             SessionScope scope,
                                             String publicPathPrefix) {
        String normalized = normalizePrefix(publicPathPrefix);
        return scoped(pathPatterns, scope, request -> normalized);
    }

    private static SessionScopeMatcher scoped(List<String> pathPatterns,
                                              SessionScope scope,
                                              Function<HttpServletRequest, String> prefixResolver) {
        Objects.requireNonNull(pathPatterns, "pathPatterns");
        Objects.requireNonNull(scope, "scope");
        List<String> patterns = List.copyOf(pathPatterns);
        return (request, path) -> {
            String effectivePath = resolveEffectivePath(request, path);
            if (matchesAny(patterns, effectivePath)) {
                return Optional.of(scope.withAllowCreate(true));
            }
            String cookieValue = readCookie(request, scope.cookieName());
            boolean ownsCookie = scope.ownsSessionId(cookieValue);
            if (ownsCookie && isVaadinCallback(request)) {
                String refererPath = extractStrippedRefererPath(request, prefixResolver.apply(request));
                if (refererPath != null && !matchesAny(patterns, refererPath)) {
                    return Optional.empty();
                }
                return Optional.of(scope.withAllowCreate(false));
            }
            return Optional.empty();
        };
    }

    /**
     * Supports coexisting frontend and admin Vaadin Flow apps in the same servlet container and
     * browser without session collision.
     */
    public static SessionScopeMatcher coexist(List<String> frontendPatterns,
                                              SessionScope frontendScope,
                                              List<String> adminPatterns,
                                              SessionScope adminScope) {
        return coexist(frontendPatterns, frontendScope, adminPatterns, adminScope, "");
    }

    public static SessionScopeMatcher coexist(List<String> frontendPatterns,
                                              SessionScope frontendScope,
                                              List<String> adminPatterns,
                                              SessionScope adminScope,
                                              String publicPathPrefix) {
        String normalized = normalizePrefix(publicPathPrefix);
        return coexist(frontendPatterns, frontendScope, adminPatterns, adminScope,
                request -> normalized, true);
    }

    public static SessionScopeMatcher coexist(List<String> frontendPatterns,
                                              SessionScope frontendScope,
                                              List<String> adminPatterns,
                                              SessionScope adminScope,
                                              String publicPathPrefix,
                                              boolean preferFrontendOnNoRefererCallback) {
        String normalized = normalizePrefix(publicPathPrefix);
        return coexist(frontendPatterns, frontendScope, adminPatterns, adminScope,
                request -> normalized, preferFrontendOnNoRefererCallback);
    }

    private static SessionScopeMatcher coexist(List<String> frontendPatterns,
                                               SessionScope frontendScope,
                                               List<String> adminPatterns,
                                               SessionScope adminScope,
                                               Function<HttpServletRequest, String> prefixResolver,
                                               boolean preferFrontendOnNoRefererCallback) {
        Objects.requireNonNull(frontendPatterns, "frontendPatterns");
        Objects.requireNonNull(frontendScope, "frontendScope");
        Objects.requireNonNull(adminPatterns, "adminPatterns");
        Objects.requireNonNull(adminScope, "adminScope");
        List<String> front = List.copyOf(frontendPatterns);
        List<String> admin = List.copyOf(adminPatterns);

        return (request, path) -> {
            // 1. Vaadin callbacks (v-r=uidl / heartbeat / push) on a shared servlet root
            //    (e.g. POST /admin/?v-r=uidl or POST /?v-r=uidl) cannot be classified by the
            //    request path alone when adminPatterns covers the servlet root. Disambiguate via
            //    stripped Referer first, then via scope cookies and the no-referrer strategy.
            if (isVaadinCallback(request)) {
                return matchCallbackInCoexist(
                        request, path, front, frontendScope, admin, adminScope,
                        prefixResolver.apply(request), preferFrontendOnNoRefererCallback);
            }

            // 2. Document requests & Vaadin v-r=init&location=... bootstrap requests:
            //    combine servlet path + location before pattern matching so frontend init
            //    requests under a shared servlet root (e.g. /admin/?v-r=init&location=projects/...)
            //    resolve to the more specific frontend pattern.
            String effectivePath = resolveEffectivePath(request, path);
            Optional<SessionScope> byPath = matchByPatterns(effectivePath, front, frontendScope, admin, adminScope);
            if (byPath.isPresent()) {
                return byPath.map(scope -> scope.withAllowCreate(true));
            }

            // 3. Fallback when neither path pattern matches: check stripped Referer, then cookies.
            String refererPath = extractStrippedRefererPath(request, prefixResolver.apply(request));
            if (refererPath != null) {
                Optional<SessionScope> byReferer = matchByPatterns(refererPath, front, frontendScope, admin, adminScope);
                if (byReferer.isPresent()) {
                    return byReferer.map(scope -> scope.withAllowCreate(false));
                }
            }
            boolean hasFrontCookie = frontendScope.ownsSessionId(readCookie(request, frontendScope.cookieName()));
            boolean hasAdminCookie = adminScope.ownsSessionId(readCookie(request, adminScope.cookieName()));
            if (hasFrontCookie && !hasAdminCookie) {
                return Optional.of(frontendScope.withAllowCreate(false));
            }
            if (hasAdminCookie && !hasFrontCookie) {
                return Optional.of(adminScope.withAllowCreate(false));
            }
            return Optional.empty();
        };
    }

    private static Optional<SessionScope> matchCallbackInCoexist(HttpServletRequest request,
                                                                 String path,
                                                                 List<String> front,
                                                                 SessionScope frontendScope,
                                                                 List<String> admin,
                                                                 SessionScope adminScope,
                                                                 String publicPathPrefix,
                                                                 boolean preferFrontendOnNoRefererCallback) {
        String refererPath = extractStrippedRefererPath(request, publicPathPrefix);
        if (refererPath != null) {
            Optional<SessionScope> byReferer = matchByPatterns(refererPath, front, frontendScope, admin, adminScope);
            if (byReferer.isPresent()) {
                return byReferer.map(scope -> scope.withAllowCreate(false));
            }
        }

        boolean hasFrontCookie = frontendScope.ownsSessionId(readCookie(request, frontendScope.cookieName()));
        boolean hasAdminCookie = adminScope.ownsSessionId(readCookie(request, adminScope.cookieName()));
        if (hasFrontCookie && !hasAdminCookie) {
            return Optional.of(frontendScope.withAllowCreate(false));
        }
        if (hasAdminCookie && !hasFrontCookie) {
            return Optional.of(adminScope.withAllowCreate(false));
        }
        if (hasFrontCookie && hasAdminCookie) {
            // Same-origin admin tabs send a Referer header; embedded frontends with
            // referrerpolicy="no-referrer" omit Referer while sharing the browser cookie jar.
            if (refererPath == null && preferFrontendOnNoRefererCallback) {
                return Optional.of(frontendScope.withAllowCreate(false));
            }
            return Optional.of(adminScope.withAllowCreate(false));
        }

        // Neither scope cookie is present on a callback: fall back to path without creating a session.
        return matchByPatterns(path, front, frontendScope, admin, adminScope)
                .map(scope -> scope.withAllowCreate(false));
    }

    private static Optional<SessionScope> matchByPatterns(String path,
                                                          List<String> frontendPatterns,
                                                          SessionScope frontendScope,
                                                          List<String> adminPatterns,
                                                          SessionScope adminScope) {
        boolean matchesFrontend = matchesAny(frontendPatterns, path);
        boolean matchesAdmin = matchesAny(adminPatterns, path);
        if (matchesFrontend && !matchesAdmin) {
            return Optional.of(frontendScope);
        }
        if (matchesAdmin && !matchesFrontend) {
            return Optional.of(adminScope);
        }
        if (matchesFrontend && matchesAdmin) {
            String bestFront = mostSpecificMatch(frontendPatterns, path);
            String bestAdmin = mostSpecificMatch(adminPatterns, path);
            int cmp = PATH_MATCHER.getPatternComparator(path).compare(bestFront, bestAdmin);
            if (cmp < 0) {
                return Optional.of(frontendScope);
            }
            if (cmp > 0) {
                return Optional.of(adminScope);
            }
            return Optional.of(adminScope);
        }
        return Optional.empty();
    }

    /**
     * Resolves Vaadin 25 {@code v-r=init&location=...} requests to their logical route path by
     * joining the servlet path and the relative {@code location} parameter.
     */
    static String resolveEffectivePath(HttpServletRequest request, String path) {
        if (!"init".equals(queryParam(request, "v-r"))) {
            return path;
        }
        String location = queryParam(request, "location");
        if (location == null || location.isBlank()) {
            return path;
        }
        String cleanLocation = stripQueryAndFragment(location.trim());
        while (cleanLocation.startsWith("/")) {
            cleanLocation = cleanLocation.substring(1);
        }
        if (cleanLocation.isEmpty() || containsTraversal(cleanLocation)) {
            return path;
        }
        String base = (path == null || path.isEmpty()) ? "/" : path;
        if (!base.endsWith("/")) {
            base = base + "/";
        }
        return base + cleanLocation;
    }

    static boolean isVaadinCallback(HttpServletRequest request) {
        String vr = queryParam(request, "v-r");
        return "uidl".equals(vr) || "heartbeat".equals(vr) || "push".equals(vr);
    }

    static String extractStrippedRefererPath(HttpServletRequest request, String normalizedPublicPrefix) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return null;
        }
        String refererPath;
        try {
            refererPath = URI.create(referer.trim()).getPath();
        } catch (IllegalArgumentException ex) {
            return null;
        }
        if (refererPath == null || refererPath.isBlank()) {
            return null;
        }
        if (normalizedPublicPrefix != null && !normalizedPublicPrefix.isEmpty()) {
            if (refererPath.equals(normalizedPublicPrefix)) {
                return "/";
            }
            if (refererPath.startsWith(normalizedPublicPrefix + "/")) {
                return refererPath.substring(normalizedPublicPrefix.length());
            }
        }
        return refererPath;
    }

    private static Function<HttpServletRequest, String> prefixResolver(PublicPathPrefixProperties properties) {
        if (properties == null || !properties.isEnabled()) {
            return request -> "";
        }
        String staticPrefix = normalizePrefix(properties.getPath());
        String headerName = properties.getHeaderName() == null ? "" : properties.getHeaderName().trim();
        if (headerName.isEmpty()) {
            return request -> staticPrefix;
        }
        return request -> {
            String header = request.getHeader(headerName);
            if (header != null && !header.isBlank()) {
                int comma = header.indexOf(',');
                String first = comma >= 0 ? header.substring(0, comma) : header;
                try {
                    String normalized = PublicPathPrefixFilter.normalize(first);
                    if (!normalized.isEmpty()) {
                        return normalized;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Fall back to static prefix when header value is malformed.
                }
            }
            return staticPrefix;
        };
    }

    private static String normalizePrefix(String raw) {
        return (raw == null || raw.isBlank()) ? "" : PublicPathPrefixFilter.normalize(raw);
    }

    private static String queryParam(HttpServletRequest request, String name) {
        String param = request.getParameter(name);
        if (param != null) {
            return param;
        }
        String query = request.getQueryString();
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (name.equals(decodeQueryPart(key))) {
                return eq < 0 ? "" : decodeQueryPart(pair.substring(eq + 1));
            }
        }
        return null;
    }

    private static String decodeQueryPart(String raw) {
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return raw;
        }
    }

    private static String stripQueryAndFragment(String value) {
        int query = value.indexOf('?');
        int fragment = value.indexOf('#');
        int cut = query < 0 ? fragment : (fragment < 0 ? query : Math.min(query, fragment));
        return cut < 0 ? value : value.substring(0, cut);
    }

    private static boolean containsTraversal(String path) {
        return path.equals("..") || path.startsWith("../") || path.endsWith("/..") || path.contains("/../");
    }

    private static boolean matchesAny(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (pattern != null && !pattern.isBlank() && PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private static String mostSpecificMatch(List<String> patterns, String path) {
        return patterns.stream()
                .filter(p -> p != null && !p.isBlank() && PATH_MATCHER.match(p, path))
                .sorted(PATH_MATCHER.getPatternComparator(path))
                .findFirst()
                .orElse("/**");
    }

    static String readCookie(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())
                    && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
