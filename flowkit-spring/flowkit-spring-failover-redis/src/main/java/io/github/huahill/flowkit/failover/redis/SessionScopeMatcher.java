package io.github.huahill.flowkit.failover.redis;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;

/**
 * Pluggable strategy determining whether a request participates in fenced Redis session failover
 * and which {@link SessionScope} (cookie name, session ID prefix, Redis namespace) it belongs to.
 *
 * <p>Returning {@link Optional#empty()} lets the request pass through untouched to the native
 * servlet container without acquiring a Redis session lease.</p>
 */
@FunctionalInterface
public interface SessionScopeMatcher {

    Optional<SessionScope> match(HttpServletRequest request, String requestPath);
}
