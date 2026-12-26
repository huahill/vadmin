package io.github.huahill.flowkit.failover.redis;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.util.AntPathMatcher;

/**
 * Built-in {@link SessionScopeMatcher} factories covering all three deployment modes
 * (frontend-only, admin-only, and coexisting admin + frontend) plus unified single-scope mode.
 */
public final class SessionScopeMatchers {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private SessionScopeMatchers() {
    }

    public static SessionScopeMatcher fromProperties(SessionFailoverProperties properties) {
        Objects.requireNonNull(properties, "properties");
        return switch (properties.getMode()) {
            case ALL -> all(properties.getDefaultScope().toSessionScope(true));
            case FRONTEND_ONLY -> scoped(
                    properties.getFrontend().getPathPatterns(),
                    properties.getFrontend().toSessionScope(true));
            case ADMIN_ONLY -> scoped(
                    properties.getAdmin().getPathPatterns(),
                    properties.getAdmin().toSessionScope(true));
            case COEXIST -> coexist(
                    properties.getFrontend().getPathPatterns(),
                    properties.getFrontend().toSessionScope(true),
                    properties.getAdmin().getPathPatterns(),
                    properties.getAdmin().toSessionScope(true));
        };
    }

    /** Matches every non-bypassed request under a single scope. */
    public static SessionScopeMatcher all(SessionScope scope) {
        Objects.requireNonNull(scope, "scope");
        return (request, path) -> Optional.of(scope);
    }

    /**
     * Matches requests whose path matches {@code pathPatterns}, OR requests (such as Vaadin UIDL
     * POSTs) that already carry a valid failover cookie for {@code scope}.
     */
    public static SessionScopeMatcher scoped(List<String> pathPatterns, SessionScope scope) {
        Objects.requireNonNull(pathPatterns, "pathPatterns");
        Objects.requireNonNull(scope, "scope");
        List<String> patterns = List.copyOf(pathPatterns);
        return (request, path) -> {
            boolean pathMatches = matchesAny(patterns, path);
            String cookieValue = readCookie(request, scope.cookieName());
            boolean ownsCookie = scope.ownsSessionId(cookieValue);
            if (pathMatches) {
                return Optional.of(scope.withAllowCreate(true));
            }
            if (ownsCookie) {
                return Optional.of(scope.withAllowCreate(false));
            }
            return Optional.empty();
        };
    }

    /**
     * Supports coexisting frontend and admin Vaadin Flow apps in the same servlet container and
     * browser without session collision.
     *
     * <p>More specific path patterns are checked first (frontend paths before admin paths when
     * admin owns a broader root, or by matching path pattern directly). Requests carrying an
     * isolated scope cookie (for example UIDL callbacks) bind to the owning scope cleanly.</p>
     */
    public static SessionScopeMatcher coexist(List<String> frontendPatterns,
                                              SessionScope frontendScope,
                                              List<String> adminPatterns,
                                              SessionScope adminScope) {
        Objects.requireNonNull(frontendPatterns, "frontendPatterns");
        Objects.requireNonNull(frontendScope, "frontendScope");
        Objects.requireNonNull(adminPatterns, "adminPatterns");
        Objects.requireNonNull(adminScope, "adminScope");
        List<String> front = List.copyOf(frontendPatterns);
        List<String> admin = List.copyOf(adminPatterns);

        return (request, path) -> {
            boolean matchesFrontend = matchesAny(front, path);
            boolean matchesAdmin = matchesAny(admin, path);

            if (matchesFrontend && !matchesAdmin) {
                return Optional.of(frontendScope.withAllowCreate(true));
            }
            if (matchesAdmin && !matchesFrontend) {
                return Optional.of(adminScope.withAllowCreate(true));
            }
            if (matchesFrontend && matchesAdmin) {
                // Both patterns match (for example admin="/**" and frontend="/app/**"):
                // pick whichever pattern is more specific, or disambiguate via Referer/cookie.
                String bestFront = mostSpecificMatch(front, path);
                String bestAdmin = mostSpecificMatch(admin, path);
                int cmp = PATH_MATCHER.getPatternComparator(path).compare(bestFront, bestAdmin);
                if (cmp < 0) {
                    return Optional.of(frontendScope.withAllowCreate(true));
                }
                if (cmp > 0) {
                    return Optional.of(adminScope.withAllowCreate(true));
                }
                // Equal specificity (for example Vaadin UIDL POST to "/" with both scopes active):
                // check Referer path first so tabs in the same browser stay bound to their own scope.
                Optional<SessionScope> byReferer = matchByReferer(request, front, frontendScope, admin, adminScope);
                if (byReferer.isPresent()) {
                    return byReferer;
                }
                boolean hasFrontCookie = frontendScope.ownsSessionId(readCookie(request, frontendScope.cookieName()));
                boolean hasAdminCookie = adminScope.ownsSessionId(readCookie(request, adminScope.cookieName()));
                if (hasFrontCookie && !hasAdminCookie) {
                    return Optional.of(frontendScope.withAllowCreate(false));
                }
                if (hasAdminCookie && !hasFrontCookie) {
                    return Optional.of(adminScope.withAllowCreate(false));
                }
                return Optional.of(adminScope.withAllowCreate(true));
            }

            // Neither path pattern matched (for example root Vaadin UIDL endpoint "/?v-r=uidl"):
            // disambiguate via Referer first, then fall back to whichever scope cookie is present.
            Optional<SessionScope> byReferer = matchByReferer(request, front, frontendScope, admin, adminScope);
            if (byReferer.isPresent()) {
                return byReferer.map(scope -> scope.withAllowCreate(false));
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

    private static Optional<SessionScope> matchByReferer(HttpServletRequest request,
                                                         List<String> frontendPatterns,
                                                         SessionScope frontendScope,
                                                         List<String> adminPatterns,
                                                         SessionScope adminScope) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return Optional.empty();
        }
        String refererPath;
        try {
            refererPath = java.net.URI.create(referer.trim()).getPath();
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (refererPath == null || refererPath.isBlank()) {
            return Optional.empty();
        }
        boolean frontMatch = matchesAny(frontendPatterns, refererPath);
        boolean adminMatch = matchesAny(adminPatterns, refererPath);
        if (frontMatch && !adminMatch) {
            return Optional.of(frontendScope);
        }
        if (adminMatch && !frontMatch) {
            return Optional.of(adminScope);
        }
        if (frontMatch && adminMatch) {
            String bestFront = mostSpecificMatch(frontendPatterns, refererPath);
            String bestAdmin = mostSpecificMatch(adminPatterns, refererPath);
            int cmp = PATH_MATCHER.getPatternComparator(refererPath).compare(bestFront, bestAdmin);
            if (cmp < 0) {
                return Optional.of(frontendScope);
            }
            if (cmp > 0) {
                return Optional.of(adminScope);
            }
        }
        return Optional.empty();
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
