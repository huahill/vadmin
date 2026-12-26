package io.github.huahill.flowkit.failover.redis.spring;

import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository.SessionStoreUnavailableException;
import io.github.huahill.flowkit.failover.redis.RedisSessionStoreClient;
import io.lettuce.core.RedisException;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStringCommands.SetOption;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.types.Expiration;

/**
 * Spring Data Redis adapter implementing {@link RedisSessionStoreClient} on top of Spring Boot's
 * standard {@link RedisConnectionFactory}.
 */
public final class SpringDataRedisSessionStoreClient implements RedisSessionStoreClient {

    private final RedisConnectionFactory connectionFactory;

    public SpringDataRedisSessionStoreClient(RedisConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory, "connectionFactory");
    }

    @Override
    public boolean setIfAbsent(byte[] key, byte[] value, long ttlMillis) {
        Boolean acquired = execute(connection -> connection.stringCommands().set(
                key, value, Expiration.milliseconds(ttlMillis), SetOption.SET_IF_ABSENT));
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public byte[] get(byte[] key) {
        return execute(connection -> connection.stringCommands().get(key));
    }

    @Override
    public Long evalInteger(byte[] script, int keyCount, byte[]... keysAndArgs) {
        return execute(connection -> connection.scriptingCommands().eval(
                script, ReturnType.INTEGER, keyCount, keysAndArgs));
    }

    private <T> T execute(RedisCallback<T> callback) {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            return callback.doInRedis(connection);
        } catch (DataAccessException | RedisException ex) {
            throw new SessionStoreUnavailableException("Redis session store unavailable", ex);
        }
    }

    @FunctionalInterface
    private interface RedisCallback<T> {
        T doInRedis(RedisConnection connection);
    }
}
