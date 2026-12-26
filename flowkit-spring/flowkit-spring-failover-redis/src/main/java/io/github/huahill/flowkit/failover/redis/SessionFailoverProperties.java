package io.github.huahill.flowkit.failover.redis;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Runtime configuration for opt-in fenced Redis Vaadin Flow session failover.
 *
 * <p>Disabled by default ({@code enabled=false}). Redis connectivity reuses Spring Boot's
 * standard {@code spring.data.redis.*} properties (Standalone, Sentinel, Cluster, SSL, pooling).</p>
 */
@ConfigurationProperties(prefix = "flowkit.session-failover")
public class SessionFailoverProperties {

    public enum Mode {
        /** All non-bypassed Flow traffic shares one failover session scope. */
        ALL,
        /** Only frontend routes use fenced Redis failover; admin/native sessions pass through. */
        FRONTEND_ONLY,
        /** Only admin routes use fenced Redis failover; frontend/native sessions pass through. */
        ADMIN_ONLY,
        /** Both admin and frontend use fenced Redis failover with isolated cookies and key namespaces. */
        COEXIST
    }

    /**
     * Automatic per-build envelope version derived from Spring Boot {@code BuildProperties}
     * and/or {@code GitProperties}, falling back to {@link #FALLBACK_VERSION} when absent.
     */
    public static final String AUTO_VERSION = "auto";

    /** Fallback envelope version used when {@link #AUTO_VERSION} finds no build or git metadata. */
    public static final String FALLBACK_VERSION = "v1";

    private boolean enabled;
    private Mode mode = Mode.ALL;
    private String version = AUTO_VERSION;
    private String keyPrefix = "flowkit:session:";
    private Duration sessionTtl = Duration.ofHours(8);
    private Duration leaseDuration = Duration.ofSeconds(15);
    private Duration leaseRenewInterval = Duration.ofSeconds(5);
    private Duration lockAcquireTimeout = Duration.ofSeconds(5);
    private Duration lockRetryDelay = Duration.ofMillis(40);
    private List<String> bypassPaths = new ArrayList<>();
    private boolean preferFrontendOnNoRefererCallback = true;

    private ScopeProperties defaultScope = ScopeProperties.defaults(
            "default", "FLOWKIT_SID", "fk.", "/", "", List.of("/**"), false);
    private ScopeProperties frontend = ScopeProperties.defaults(
            "frontend", "FLOWKIT_FRONT_SID", "fkf.", "/", "frontend:", List.of("/app/**"), false);
    private ScopeProperties admin = ScopeProperties.defaults(
            "admin", "FLOWKIT_ADMIN_SID", "fka.", "/", "admin:",
            List.of("/admin", "/admin/**", "/oauth2/**", "/login", "/login/**", "/logout"), false);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    /**
     * Session envelope schema version. Defaults to {@value #AUTO_VERSION}, which derives a
     * deterministic per-build fingerprint from Spring Boot {@code BuildProperties} and/or
     * {@code GitProperties} so new releases cleanly reset incompatible Java-serialized Vaadin
     * sessions while identical replicas share the exact same version. Set an explicit value
     * (for example {@code v1}, {@code v2}, or {@code ${APP_IMAGE_TAG}}) to manage invalidation
     * manually.
     */
    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public Duration getSessionTtl() {
        return sessionTtl;
    }

    public void setSessionTtl(Duration sessionTtl) {
        this.sessionTtl = sessionTtl;
    }

    public Duration getLeaseDuration() {
        return leaseDuration;
    }

    public void setLeaseDuration(Duration leaseDuration) {
        this.leaseDuration = leaseDuration;
    }

    public Duration getLeaseRenewInterval() {
        return leaseRenewInterval;
    }

    public void setLeaseRenewInterval(Duration leaseRenewInterval) {
        this.leaseRenewInterval = leaseRenewInterval;
    }

    public Duration getLockAcquireTimeout() {
        return lockAcquireTimeout;
    }

    public void setLockAcquireTimeout(Duration lockAcquireTimeout) {
        this.lockAcquireTimeout = lockAcquireTimeout;
    }

    public Duration getLockRetryDelay() {
        return lockRetryDelay;
    }

    public void setLockRetryDelay(Duration lockRetryDelay) {
        this.lockRetryDelay = lockRetryDelay;
    }

    public List<String> getBypassPaths() {
        return bypassPaths;
    }

    public void setBypassPaths(List<String> bypassPaths) {
        this.bypassPaths = bypassPaths == null ? new ArrayList<>() : new ArrayList<>(bypassPaths);
    }

    /**
     * In {@link Mode#COEXIST}, when a Vaadin callback ({@code v-r=uidl|heartbeat|push}) arrives
     * at a shared servlet root with no {@code Referer} header (for example an embedded iframe with
     * {@code referrerpolicy="no-referrer"}) while the browser carries both admin and frontend
     * cookies, prefer the frontend scope when {@code true}.
     */
    public boolean isPreferFrontendOnNoRefererCallback() {
        return preferFrontendOnNoRefererCallback;
    }

    public void setPreferFrontendOnNoRefererCallback(boolean preferFrontendOnNoRefererCallback) {
        this.preferFrontendOnNoRefererCallback = preferFrontendOnNoRefererCallback;
    }

    public ScopeProperties getDefaultScope() {
        return defaultScope;
    }

    public void setDefaultScope(ScopeProperties defaultScope) {
        this.defaultScope = defaultScope;
    }

    public ScopeProperties getFrontend() {
        return frontend;
    }

    public void setFrontend(ScopeProperties frontend) {
        this.frontend = frontend;
    }

    public ScopeProperties getAdmin() {
        return admin;
    }

    public void setAdmin(ScopeProperties admin) {
        this.admin = admin;
    }

    public void validateWhenEnabled() {
        if (!enabled) {
            return;
        }
        if (mode == null) {
            throw new IllegalArgumentException("flowkit.session-failover.mode must not be null");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("flowkit.session-failover.version must not be blank");
        }
        if (keyPrefix == null || keyPrefix.isBlank()) {
            throw new IllegalArgumentException("flowkit.session-failover.key-prefix must not be blank");
        }
        if (sessionTtl == null || sessionTtl.isZero() || sessionTtl.isNegative()) {
            throw new IllegalArgumentException("flowkit.session-failover.session-ttl must be positive");
        }
        if (leaseDuration == null || leaseDuration.toMillis() < 200) {
            throw new IllegalArgumentException("flowkit.session-failover.lease-duration must be at least 200ms");
        }
        if (leaseRenewInterval == null || leaseRenewInterval.isZero() || leaseRenewInterval.isNegative()
                || !leaseRenewInterval.minus(leaseDuration).isNegative()) {
            throw new IllegalArgumentException(
                    "flowkit.session-failover.lease-renew-interval must be positive and shorter than lease-duration");
        }
        if (lockAcquireTimeout == null || lockAcquireTimeout.isNegative()) {
            throw new IllegalArgumentException("flowkit.session-failover.lock-acquire-timeout must not be negative");
        }
        if (lockRetryDelay == null || lockRetryDelay.isZero() || lockRetryDelay.isNegative()) {
            throw new IllegalArgumentException("flowkit.session-failover.lock-retry-delay must be positive");
        }
        if (mode == Mode.COEXIST) {
            if (admin.getCookieName().equalsIgnoreCase(frontend.getCookieName())
                    && admin.getSessionIdPrefix().equals(frontend.getSessionIdPrefix())) {
                throw new IllegalArgumentException(
                        "COEXIST mode requires distinct cookie-name or session-id-prefix between admin and frontend scopes");
            }
        }
    }

    public static class ScopeProperties {
        private String name;
        private String cookieName;
        private String sessionIdPrefix;
        private String cookiePath = "/";
        private String keyNamespace = "";
        private List<String> pathPatterns = new ArrayList<>();
        private boolean passthroughForeignSessions;

        static ScopeProperties defaults(String name, String cookieName, String sessionIdPrefix,
                                        String cookiePath, String keyNamespace, List<String> pathPatterns,
                                        boolean passthroughForeignSessions) {
            var props = new ScopeProperties();
            props.name = name;
            props.cookieName = cookieName;
            props.sessionIdPrefix = sessionIdPrefix;
            props.cookiePath = cookiePath;
            props.keyNamespace = keyNamespace;
            props.pathPatterns = new ArrayList<>(pathPatterns);
            props.passthroughForeignSessions = passthroughForeignSessions;
            return props;
        }

        public SessionScope toSessionScope(boolean allowCreate) {
            return new SessionScope(
                    name, cookieName, sessionIdPrefix, cookiePath, keyNamespace,
                    allowCreate, passthroughForeignSessions);
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getCookieName() {
            return cookieName;
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public String getSessionIdPrefix() {
            return sessionIdPrefix;
        }

        public void setSessionIdPrefix(String sessionIdPrefix) {
            this.sessionIdPrefix = sessionIdPrefix;
        }

        public String getCookiePath() {
            return cookiePath;
        }

        public void setCookiePath(String cookiePath) {
            this.cookiePath = cookiePath;
        }

        public String getKeyNamespace() {
            return keyNamespace;
        }

        public void setKeyNamespace(String keyNamespace) {
            this.keyNamespace = keyNamespace;
        }

        public List<String> getPathPatterns() {
            return pathPatterns;
        }

        public void setPathPatterns(List<String> pathPatterns) {
            this.pathPatterns = pathPatterns == null ? new ArrayList<>() : new ArrayList<>(pathPatterns);
        }

        public boolean isPassthroughForeignSessions() {
            return passthroughForeignSessions;
        }

        public void setPassthroughForeignSessions(boolean passthroughForeignSessions) {
            this.passthroughForeignSessions = passthroughForeignSessions;
        }
    }
}
