package io.github.huahill.flowkit.failover.redis;

/**
 * Runtime-neutral Redis primitive SPI used by {@link FencedRedisSessionRepository}.
 *
 * <p>Keeping the repository bound only to these three operations decouples Lua fencing,
 * lease renewal, and versioned session envelopes from Spring Data Redis or any specific
 * Redis client library.</p>
 */
public interface RedisSessionStoreClient {

    /**
     * Atomically sets {@code key} to {@code value} with a millisecond TTL only when absent.
     *
     * @throws FencedRedisSessionRepository.SessionStoreUnavailableException on Redis I/O failure
     */
    boolean setIfAbsent(byte[] key, byte[] value, long ttlMillis);

    /**
     * Reads the raw bytes stored at {@code key}, or {@code null} when absent.
     *
     * @throws FencedRedisSessionRepository.SessionStoreUnavailableException on Redis I/O failure
     */
    byte[] get(byte[] key);

    /**
     * Executes an atomic Lua script returning an integer reply.
     *
     * @throws FencedRedisSessionRepository.SessionStoreUnavailableException on Redis I/O failure
     */
    Long evalInteger(byte[] script, int keyCount, byte[]... keysAndArgs);
}
