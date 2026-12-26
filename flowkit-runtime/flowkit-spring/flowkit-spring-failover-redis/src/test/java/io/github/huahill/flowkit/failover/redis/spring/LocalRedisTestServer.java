package io.github.huahill.flowkit.failover.redis.spring;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * Ephemeral local {@code redis-server} launcher for fenced Redis integration tests.
 * Skips cleanly via {@link Assumptions} when no local {@code redis-server} binary is installed.
 */
final class LocalRedisTestServer implements AutoCloseable {
    private static final List<String> CANDIDATES = List.of(
            "/opt/homebrew/bin/redis-server",
            "/usr/local/bin/redis-server",
            "/usr/bin/redis-server",
            "redis-server"
    );

    private final int port;
    private Process process;

    private LocalRedisTestServer(int port, Process process) {
        this.port = port;
        this.process = process;
    }

    static LocalRedisTestServer startOrSkip() throws IOException {
        String binary = findBinary();
        Assumptions.assumeTrue(binary != null, "Local redis-server binary not available; skipping real-Redis test");
        int port = findFreePort();
        Process started = new ProcessBuilder(
                binary,
                "--bind", "127.0.0.1",
                "--port", Integer.toString(port),
                "--save", "",
                "--appendonly", "no",
                "--loglevel", "warning"
        ).redirectErrorStream(true).start();
        waitUntilListening(port, started);
        return new LocalRedisTestServer(port, started);
    }

    LettuceConnectionFactory newConnectionFactory(Duration commandTimeout) {
        var standalone = new RedisStandaloneConfiguration("127.0.0.1", port);
        var clientConfig = LettuceClientConfiguration.builder()
                .commandTimeout(commandTimeout)
                .shutdownTimeout(Duration.ofMillis(200))
                .build();
        var factory = new LettuceConnectionFactory(standalone, clientConfig);
        factory.afterPropertiesSet();
        return factory;
    }

    void stopNow() {
        if (process != null) {
            process.destroyForcibly();
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            process = null;
        }
    }

    @Override
    public void close() {
        stopNow();
    }

    private static String findBinary() {
        for (String candidate : CANDIDATES) {
            if (candidate.startsWith("/")) {
                if (Files.isExecutable(Path.of(candidate))) {
                    return candidate;
                }
            } else {
                try {
                    Process check = new ProcessBuilder("which", candidate).start();
                    if (check.waitFor() == 0) {
                        return candidate;
                    }
                } catch (Exception ignored) {
                    // continue
                }
            }
        }
        return null;
    }

    private static int findFreePort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void waitUntilListening(int port, Process process) throws IOException {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive()) {
                throw new IOException("redis-server exited unexpectedly with code " + process.exitValue());
            }
            try (var ignored = new Socket("127.0.0.1", port)) {
                return;
            } catch (IOException waiting) {
                try {
                    Thread.sleep(30);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted waiting for redis-server", e);
                }
            }
        }
        process.destroyForcibly();
        throw new IOException("Timed out waiting for redis-server on port " + port);
    }
}
