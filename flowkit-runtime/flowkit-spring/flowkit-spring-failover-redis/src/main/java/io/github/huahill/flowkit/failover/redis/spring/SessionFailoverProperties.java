package io.github.huahill.flowkit.failover.redis.spring;

import io.github.huahill.flowkit.failover.redis.SessionFailoverConfig;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Spring Boot {@link ConfigurationProperties} binding for {@link SessionFailoverConfig}.
 *
 * <p>Disabled by default ({@code enabled=false}). Redis connectivity reuses Spring Boot's
 * standard {@code spring.data.redis.*} properties (Standalone, Sentinel, Cluster, SSL, pooling).</p>
 */
@ConfigurationProperties(prefix = "flowkit.session-failover")
public class SessionFailoverProperties extends SessionFailoverConfig {
}
