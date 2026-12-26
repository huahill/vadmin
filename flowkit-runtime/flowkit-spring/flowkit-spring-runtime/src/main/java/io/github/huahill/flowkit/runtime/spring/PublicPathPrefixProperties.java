package io.github.huahill.flowkit.runtime.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for rewriting outbound redirects and root-scoped cookies when a reverse proxy
 * or API gateway strips a public path prefix before forwarding requests to the application.
 *
 * <p>Inactive by default: rewriting only takes effect when {@link #isEnabled()} is {@code true}
 * and either {@link #getPath()} or {@link #getHeaderName()} resolves to a non-empty path prefix.</p>
 */
@ConfigurationProperties(prefix = "flowkit.web.public-path-prefix")
public class PublicPathPrefixProperties {

    /** Master switch. Even when true, rewriting stays inert until a prefix path or header is configured. */
    private boolean enabled = true;

    /** Static public path prefix stripped by the reverse proxy, for example {@code /app} or {@code /rdc-ci}. */
    private String path = "";

    /** Optional trusted request header carrying the stripped public prefix, for example {@code X-Forwarded-Prefix}. */
    private String headerName = "";

    /** Whether to rewrite same-host and root-relative {@code Location} redirect headers. */
    private boolean rewriteRedirects = true;

    /** Whether to rewrite root-scoped ({@code Path=/}) {@code Set-Cookie} headers and added cookies. */
    private boolean rewriteCookies = true;

    /** Whether to configure the servlet container session cookie path when a static {@link #path} is set. */
    private boolean rewriteSessionCookiePath = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getHeaderName() {
        return headerName;
    }

    public void setHeaderName(String headerName) {
        this.headerName = headerName;
    }

    public boolean isRewriteRedirects() {
        return rewriteRedirects;
    }

    public void setRewriteRedirects(boolean rewriteRedirects) {
        this.rewriteRedirects = rewriteRedirects;
    }

    public boolean isRewriteCookies() {
        return rewriteCookies;
    }

    public void setRewriteCookies(boolean rewriteCookies) {
        this.rewriteCookies = rewriteCookies;
    }

    public boolean isRewriteSessionCookiePath() {
        return rewriteSessionCookiePath;
    }

    public void setRewriteSessionCookiePath(boolean rewriteSessionCookiePath) {
        this.rewriteSessionCookiePath = rewriteSessionCookiePath;
    }
}
