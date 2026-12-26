package io.github.huahill.flowkit.failover.redis;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope.DecodeStatus;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope.SessionSnapshot;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.Serial;
import java.io.Serializable;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class SessionEnvelopeTest {

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachLogAppender() {
        logger = (Logger) LoggerFactory.getLogger(SessionEnvelope.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachLogAppender() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void roundTripsValidEnvelopeWithoutWarnings() throws Exception {
        byte[] encoded = SessionEnvelope.encode("v1", new SessionSnapshot(
                "fka.secret-session-token", 100L, 200L, 3600, Map.of("key", "value")));

        var decoded = SessionEnvelope.decode("v1", encoded);

        assertThat(decoded.status()).isEqualTo(DecodeStatus.LOADED);
        assertThat(decoded.snapshot().attributes()).containsEntry("key", "value");
        assertThat(warnEvents()).isEmpty();
    }

    @Test
    void degradesVersionMismatchQuietlyWithoutWarning() throws Exception {
        byte[] encoded = SessionEnvelope.encode("v1", new SessionSnapshot(
                "fka.secret-session-token", 100L, 200L, 3600, Map.of("key", "value")));

        var decoded = SessionEnvelope.decode("v2", encoded);

        assertThat(decoded.status()).isEqualTo(DecodeStatus.INCOMPATIBLE);
        assertThat(warnEvents()).isEmpty();
    }

    @Test
    void logsSanitizedWarningWhenSameVersionDeserializationFails() throws Exception {
        String sessionToken = "fka.sensitive-session-id-should-not-be-logged";
        byte[] encoded = SessionEnvelope.encode("v1", new SessionSnapshot(
                sessionToken, 100L, 200L, 3600, Map.of("broken", new FailingOnReadObject())));

        var decoded = SessionEnvelope.decode("v1", encoded);

        assertThat(decoded.status()).isEqualTo(DecodeStatus.INCOMPATIBLE);
        assertThat(warnEvents())
                .hasSize(1)
                .first()
                .satisfies(event -> {
                    assertThat(event.getFormattedMessage())
                            .contains("version=v1")
                            .contains("InvalidObjectException")
                            .contains("ClassCastException")
                            .contains("simulated cyclic lambda cast failure")
                            .doesNotContain(sessionToken);
                    assertThat(event.getThrowableProxy()).isNotNull();
                });
    }

    private java.util.List<ILoggingEvent> warnEvents() {
        return appender.list.stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .toList();
    }

    private static final class FailingOnReadObject implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;

        @Serial
        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            var invalid = new InvalidObjectException("ReflectiveOperationException during deserialization");
            invalid.initCause(new ClassCastException("simulated cyclic lambda cast failure"));
            throw invalid;
        }
    }
}
