package io.github.huahill.flowkit.failover.redis.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.LoadStatus;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.SessionLeaseTimeoutException;
import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.SessionStoreUnavailableException;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope.SessionSnapshot;
import io.github.huahill.flowkit.failover.redis.SessionScope;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

class FencedRedisSessionRepositoryTest {
    private LocalRedisTestServer redisServer;
    private LettuceConnectionFactory connectionFactory;
    private FencedRedisSessionRepository nodeA;
    private FencedRedisSessionRepository nodeB;
    private FencedRedisSessionRepository nodeCIncompatible;

    @BeforeEach
    void setUp() throws Exception {
        redisServer = LocalRedisTestServer.startOrSkip();
        connectionFactory = redisServer.newConnectionFactory(Duration.ofSeconds(1));
        var redisClient = new SpringDataRedisSessionStoreClient(connectionFactory);
        nodeA = new FencedRedisSessionRepository(redisClient, props("v1", 400, 120, 250));
        nodeB = new FencedRedisSessionRepository(redisClient, props("v1", 400, 120, 250));
        nodeCIncompatible = new FencedRedisSessionRepository(redisClient, props("v2", 400, 120, 250));
    }

    @AfterEach
    void tearDown() {
        if (nodeA != null) nodeA.close();
        if (nodeB != null) nodeB.close();
        if (nodeCIncompatible != null) nodeCIncompatible.close();
        if (connectionFactory != null) connectionFactory.destroy();
        if (redisServer != null) redisServer.close();
    }

    private static SessionFailoverProperties props(String version, long leaseMs, long renewMs, long waitMs) {
        var p = new SessionFailoverProperties();
        p.setEnabled(true);
        p.setVersion(version);
        p.setKeyPrefix("test:flowkit:failover:");
        p.setSessionTtl(Duration.ofMinutes(10));
        p.setLeaseDuration(Duration.ofMillis(leaseMs));
        p.setLeaseRenewInterval(Duration.ofMillis(renewMs));
        p.setLockAcquireTimeout(Duration.ofMillis(waitMs));
        p.setLockRetryDelay(Duration.ofMillis(20));
        return p;
    }

    @Test
    void renewsLeaseDuringSlowRequestAndRejectsConcurrentAcquirerWithTimeout() throws Exception {
        String sessionId = SessionScope.defaultScope().newSessionId();
        var leaseA = nodeA.acquireLease(sessionId);

        assertThatThrownBy(() -> nodeB.acquireLease(sessionId))
                .isInstanceOf(SessionLeaseTimeoutException.class);

        Thread.sleep(600);
        assertThat(leaseA.renewals()).isGreaterThanOrEqualTo(2);

        boolean saved = nodeA.saveAndRelease(leaseA, new SessionSnapshot(
                sessionId, 100L, 200L, 600, Map.of("keyword", "slow-ok")));
        assertThat(saved).isTrue();

        var leaseB = nodeB.acquireLease(sessionId);
        var loaded = nodeB.load(sessionId);
        assertThat(loaded.status()).isEqualTo(LoadStatus.LOADED);
        assertThat(loaded.snapshot().attributes()).containsEntry("keyword", "slow-ok");
        assertThat(nodeB.releaseOnly(leaseB)).isTrue();
    }

    @Test
    void atomicallyRejectsStalePausedNodeWriteAndDeleteWithoutClobberingTakeoverNode() throws Exception {
        String sessionId = SessionScope.defaultScope().newSessionId();

        var staleLeaseA = nodeA.acquireLease(sessionId);
        staleLeaseA.stopRenewal();
        Thread.sleep(500);

        var leaseB = nodeB.acquireLease(sessionId);
        assertThat(nodeB.saveAndRelease(leaseB, new SessionSnapshot(
                sessionId, 100L, 300L, 600, Map.of("state", "node-b-newer")))).isTrue();

        boolean staleSaved = nodeA.saveAndRelease(staleLeaseA, new SessionSnapshot(
                sessionId, 100L, 150L, 600, Map.of("state", "node-a-stale")));
        assertThat(staleSaved).isFalse();

        var activeLeaseB = nodeB.acquireLease(sessionId);
        assertThat(nodeA.deleteAndRelease(staleLeaseA)).isFalse();
        var loaded = nodeB.load(sessionId);
        assertThat(loaded.status()).isEqualTo(LoadStatus.LOADED);
        assertThat(loaded.snapshot().attributes()).containsEntry("state", "node-b-newer");
        assertThat(nodeB.releaseOnly(activeLeaseB)).isTrue();
    }

    @Test
    void detectsIncompatibleVersionCleanlyAndFailsClosedWhenRedisStops() throws Exception {
        String sessionId = SessionScope.defaultScope().newSessionId();
        var leaseA = nodeA.acquireLease("admin:", sessionId);
        assertThat(nodeA.saveAndRelease(leaseA, new SessionSnapshot(
                sessionId, 100L, 200L, 600, Map.of("tab", "A")))).isTrue();

        // Different namespace stays isolated even for the exact same session ID string.
        assertThat(nodeA.load("frontend:", sessionId).status()).isEqualTo(LoadStatus.MISSING);

        var leaseC = nodeCIncompatible.acquireLease("admin:", sessionId);
        assertThat(nodeCIncompatible.load("admin:", sessionId).status()).isEqualTo(LoadStatus.INCOMPATIBLE);
        assertThat(nodeCIncompatible.deleteAndRelease(leaseC)).isTrue();

        redisServer.stopNow();
        assertThatThrownBy(() -> nodeA.acquireLease("admin:", sessionId))
                .isInstanceOf(SessionStoreUnavailableException.class);
    }
}
