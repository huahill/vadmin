package io.github.huahill.flowkit.failover.redis;

import io.github.huahill.flowkit.failover.redis.SessionEnvelope.DecodeStatus;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope.SessionSnapshot;
import io.lettuce.core.RedisException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStringCommands.SetOption;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.types.Expiration;

/**
 * Fenced Redis session repository for Vaadin Flow multi-replica failover.
 *
 * <p>Every write, lease renewal, and deletion is guarded by an atomic Lua owner check so a
 * GC-paused or network-partitioned replica can never overwrite or delete a takeover replica's
 * newer session snapshot.</p>
 */
public final class FencedRedisSessionRepository implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(FencedRedisSessionRepository.class);

    private static final byte[] RENEW_SCRIPT = bytes("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            return 0
            """);

    private static final byte[] SAVE_AND_RELEASE_SCRIPT = bytes("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then
                return 0
            end
            redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[3])
            redis.call('DEL', KEYS[1])
            return 1
            """);

    private static final byte[] DELETE_AND_RELEASE_SCRIPT = bytes("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then
                return 0
            end
            redis.call('DEL', KEYS[2])
            redis.call('DEL', KEYS[1])
            return 1
            """);

    private static final byte[] RELEASE_SCRIPT = bytes("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """);

    public static final class SessionLeaseTimeoutException extends RuntimeException {
        public SessionLeaseTimeoutException(String message) {
            super(message);
        }
    }

    public static final class SessionStoreUnavailableException extends RuntimeException {
        public SessionStoreUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public enum LoadStatus {
        LOADED,
        MISSING,
        INCOMPATIBLE
    }

    public record LoadResult(LoadStatus status, SessionSnapshot snapshot) {
        public static LoadResult loaded(SessionSnapshot snapshot) {
            return new LoadResult(LoadStatus.LOADED, snapshot);
        }

        public static LoadResult missing() {
            return new LoadResult(LoadStatus.MISSING, null);
        }

        public static LoadResult incompatible() {
            return new LoadResult(LoadStatus.INCOMPATIBLE, null);
        }
    }

    public static final class Lease {
        private final String keyNamespace;
        private final String sessionId;
        private final String ownerToken;
        private final AtomicInteger renewalCount = new AtomicInteger();
        private volatile ScheduledFuture<?> renewFuture;

        private Lease(String keyNamespace, String sessionId, String ownerToken) {
            this.keyNamespace = keyNamespace;
            this.sessionId = sessionId;
            this.ownerToken = ownerToken;
        }

        public String keyNamespace() {
            return keyNamespace;
        }

        public String sessionId() {
            return sessionId;
        }

        public String ownerToken() {
            return ownerToken;
        }

        public int renewals() {
            return renewalCount.get();
        }

        void attachRenewal(ScheduledFuture<?> future) {
            this.renewFuture = future;
        }

        void recordRenewal() {
            renewalCount.incrementAndGet();
        }

        public void stopRenewal() {
            ScheduledFuture<?> future = this.renewFuture;
            if (future != null) {
                future.cancel(false);
                this.renewFuture = null;
            }
        }
    }

    private final RedisConnectionFactory connectionFactory;
    private final SessionFailoverProperties properties;
    private final String envelopeVersion;
    private final ScheduledExecutorService renewer;

    public FencedRedisSessionRepository(RedisConnectionFactory connectionFactory,
                                        SessionFailoverProperties properties) {
        this(connectionFactory, properties, properties.getVersion());
    }

    public FencedRedisSessionRepository(RedisConnectionFactory connectionFactory,
                                        SessionFailoverProperties properties,
                                        String envelopeVersion) {
        this.connectionFactory = connectionFactory;
        this.properties = properties;
        if (envelopeVersion == null || envelopeVersion.isBlank()) {
            throw new IllegalArgumentException("envelopeVersion must not be blank");
        }
        this.envelopeVersion = envelopeVersion.trim();
        this.renewer = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "flowkit-session-lease-renewer");
            thread.setDaemon(true);
            return thread;
        });
    }

    public String envelopeVersion() {
        return envelopeVersion;
    }

    public Lease acquireLease(String sessionId) {
        return acquireLease("", sessionId);
    }

    public Lease acquireLease(String keyNamespace, String sessionId) {
        String namespace = keyNamespace == null ? "" : keyNamespace;
        String owner = UUID.randomUUID().toString();
        byte[] lockKey = lockKey(namespace, sessionId);
        byte[] ownerBytes = bytes(owner);
        long leaseMs = properties.getLeaseDuration().toMillis();
        long retryDelayMs = properties.getLockRetryDelay().toMillis();
        long deadlineNanos = System.nanoTime() + properties.getLockAcquireTimeout().toNanos();

        while (true) {
            Boolean acquired = execute(connection -> connection.stringCommands().set(
                    lockKey, ownerBytes, Expiration.milliseconds(leaseMs), SetOption.SET_IF_ABSENT));
            if (Boolean.TRUE.equals(acquired)) {
                var lease = new Lease(namespace, sessionId, owner);
                long renewIntervalMs = properties.getLeaseRenewInterval().toMillis();
                ScheduledFuture<?> future = renewer.scheduleAtFixedRate(
                        () -> renewLease(lease), renewIntervalMs, renewIntervalMs, TimeUnit.MILLISECONDS);
                lease.attachRenewal(future);
                return lease;
            }
            long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
            if (remainingMs <= 0) {
                throw new SessionLeaseTimeoutException("Timed out acquiring session lease for " + sessionId);
            }
            try {
                Thread.sleep(Math.min(retryDelayMs, remainingMs));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new SessionLeaseTimeoutException("Interrupted while acquiring session lease for " + sessionId);
            }
        }
    }

    public LoadResult load(String sessionId) {
        return load("", sessionId);
    }

    public LoadResult load(String keyNamespace, String sessionId) {
        byte[] dataKey = dataKey(keyNamespace == null ? "" : keyNamespace, sessionId);
        byte[] raw = execute(connection -> connection.stringCommands().get(dataKey));
        if (raw == null || raw.length == 0) {
            return LoadResult.missing();
        }
        var decoded = SessionEnvelope.decode(envelopeVersion, raw);
        return decoded.status() == DecodeStatus.LOADED
                ? LoadResult.loaded(decoded.snapshot())
                : LoadResult.incompatible();
    }

    public boolean saveAndRelease(Lease lease, SessionSnapshot snapshot) throws IOException {
        lease.stopRenewal();
        byte[] encoded = SessionEnvelope.encode(envelopeVersion, snapshot);
        long ttlMs = properties.getSessionTtl().toMillis();
        Long result = execute(connection -> connection.scriptingCommands().eval(
                SAVE_AND_RELEASE_SCRIPT,
                ReturnType.INTEGER,
                2,
                lockKey(lease.keyNamespace(), lease.sessionId()),
                dataKey(lease.keyNamespace(), lease.sessionId()),
                bytes(lease.ownerToken()),
                encoded,
                bytes(Long.toString(ttlMs))));
        boolean saved = Long.valueOf(1L).equals(result);
        if (!saved) {
            LOG.warn("Rejected stale session write for session {}", lease.sessionId());
        }
        return saved;
    }

    public boolean deleteAndRelease(Lease lease) {
        lease.stopRenewal();
        Long result = execute(connection -> connection.scriptingCommands().eval(
                DELETE_AND_RELEASE_SCRIPT,
                ReturnType.INTEGER,
                2,
                lockKey(lease.keyNamespace(), lease.sessionId()),
                dataKey(lease.keyNamespace(), lease.sessionId()),
                bytes(lease.ownerToken())));
        return Long.valueOf(1L).equals(result);
    }

    public boolean releaseOnly(Lease lease) {
        lease.stopRenewal();
        Long result = execute(connection -> connection.scriptingCommands().eval(
                RELEASE_SCRIPT,
                ReturnType.INTEGER,
                1,
                lockKey(lease.keyNamespace(), lease.sessionId()),
                bytes(lease.ownerToken())));
        return Long.valueOf(1L).equals(result);
    }

    private void renewLease(Lease lease) {
        try {
            long leaseMs = properties.getLeaseDuration().toMillis();
            Long renewed = execute(connection -> connection.scriptingCommands().eval(
                    RENEW_SCRIPT,
                    ReturnType.INTEGER,
                    1,
                    lockKey(lease.keyNamespace(), lease.sessionId()),
                    bytes(lease.ownerToken()),
                    bytes(Long.toString(leaseMs))));
            if (Long.valueOf(1L).equals(renewed)) {
                lease.recordRenewal();
            } else {
                lease.stopRenewal();
            }
        } catch (RuntimeException ex) {
            LOG.debug("Lease renewal failed for session {}: {}", lease.sessionId(), ex.getMessage());
        }
    }

    private <T> T execute(RedisCallback<T> callback) {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            return callback.doInRedis(connection);
        } catch (DataAccessException | RedisException ex) {
            throw new SessionStoreUnavailableException("Redis session store unavailable", ex);
        }
    }

    private byte[] dataKey(String keyNamespace, String sessionId) {
        return bytes(properties.getKeyPrefix() + keyNamespace + "s:{" + sessionId + "}:data");
    }

    private byte[] lockKey(String keyNamespace, String sessionId) {
        return bytes(properties.getKeyPrefix() + keyNamespace + "s:{" + sessionId + "}:lock");
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        renewer.shutdownNow();
    }

    @FunctionalInterface
    private interface RedisCallback<T> {
        T doInRedis(RedisConnection connection);
    }
}
