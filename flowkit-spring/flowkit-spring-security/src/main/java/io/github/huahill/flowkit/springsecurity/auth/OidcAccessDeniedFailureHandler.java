package io.github.huahill.flowkit.springsecurity.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

public final class OidcAccessDeniedFailureHandler implements AuthenticationFailureHandler {
    static final String DEFAULT_LOGIN_PATH = "/login";
    static final String ACCESS_DENIED_QUERY = "?error=access-denied";
    static final String LOGIN_DENIED_URL = DEFAULT_LOGIN_PATH + ACCESS_DENIED_QUERY;

    private final String loginDeniedUrl;

    public OidcAccessDeniedFailureHandler() {
        this(DEFAULT_LOGIN_PATH);
    }

    public OidcAccessDeniedFailureHandler(String loginPath) {
        this.loginDeniedUrl = normalizeLoginPath(loginPath) + ACCESS_DENIED_QUERY;
    }

    /**
     * Resolves the FlowKit {@code LoginView} path from {@code vaadin.url-mapping}.
     *
     * <p>Examples: {@code "/*"} -&gt; {@code "/login"}, {@code "/admin/*"} -&gt; {@code "/admin/login"}.</p>
     */
    public static String resolveLoginPath(String vaadinUrlMapping) {
        if (vaadinUrlMapping == null || vaadinUrlMapping.isBlank()) {
            return DEFAULT_LOGIN_PATH;
        }
        String mapping = vaadinUrlMapping.trim();
        if (mapping.endsWith("/*")) {
            mapping = mapping.substring(0, mapping.length() - 2);
        } else if (mapping.endsWith("*")) {
            mapping = mapping.substring(0, mapping.length() - 1);
        }
        while (mapping.endsWith("/")) {
            mapping = mapping.substring(0, mapping.length() - 1);
        }
        if (mapping.isEmpty()) {
            return DEFAULT_LOGIN_PATH;
        }
        if (!mapping.startsWith("/")) {
            mapping = "/" + mapping;
        }
        return mapping + DEFAULT_LOGIN_PATH;
    }

    private static String normalizeLoginPath(String loginPath) {
        if (loginPath == null || loginPath.isBlank()) {
            return DEFAULT_LOGIN_PATH;
        }
        String normalized = loginPath.trim();
        int queryIndex = normalized.indexOf('?');
        if (queryIndex >= 0) {
            normalized = normalized.substring(0, queryIndex);
        }
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return "/".equals(normalized) ? DEFAULT_LOGIN_PATH : normalized;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        deny(request, response);
    }

    public void deny(HttpServletRequest request, HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        }
        response.sendRedirect(request.getContextPath() + loginDeniedUrl);
    }
}
