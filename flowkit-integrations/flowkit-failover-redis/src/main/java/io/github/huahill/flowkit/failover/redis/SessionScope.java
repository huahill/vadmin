package io.github.huahill.flowkit.failover.redis;

import java.util.Objects;
import java.util.UUID;

/**
 * Describes an isolated failover session scope (for example standalone frontend, admin, or
 * coexisting admin + frontend scopes in the same browser).
 *
 * <p>Distinct {@link #cookieName()}, {@link #sessionIdPrefix()}, and {@link #keyNamespace()}
 * values prevent same-browser admin logins and standalone frontend Flow sessions from colliding.</p>
 */
public record SessionScope(
        String name,
        String cookieName,
        String sessionIdPrefix,
        String cookiePath,
        String keyNamespace,
        boolean allowCreate,
        boolean passthroughForeignSessions) {

    public SessionScope {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (cookieName == null || cookieName.isBlank()) {
            throw new IllegalArgumentException("cookieName must not be blank");
        }
        if (sessionIdPrefix == null || sessionIdPrefix.isBlank()) {
            throw new IllegalArgumentException("sessionIdPrefix must not be blank");
        }
        cookiePath = (cookiePath == null || cookiePath.isBlank()) ? "/" : cookiePath.trim();
        keyNamespace = keyNamespace == null ? "" : keyNamespace.trim();
    }

    public boolean ownsSessionId(String sessionId) {
        return sessionId != null
                && sessionId.startsWith(sessionIdPrefix)
                && sessionId.length() > sessionIdPrefix.length();
    }

    public String newSessionId() {
        return sessionIdPrefix + UUID.randomUUID();
    }

    public SessionScope withAllowCreate(boolean allowCreate) {
        return new SessionScope(name, cookieName, sessionIdPrefix, cookiePath, keyNamespace,
                allowCreate, passthroughForeignSessions);
    }

    public static SessionScope defaultScope() {
        return new SessionScope("default", "FLOWKIT_SID", "fk.", "/", "", true, false);
    }

    public static SessionScope of(String name, String cookieName, String sessionIdPrefix,
                                  String cookiePath, String keyNamespace) {
        return new SessionScope(
                Objects.requireNonNull(name),
                Objects.requireNonNull(cookieName),
                Objects.requireNonNull(sessionIdPrefix),
                cookiePath,
                keyNamespace,
                true,
                false);
    }
}
