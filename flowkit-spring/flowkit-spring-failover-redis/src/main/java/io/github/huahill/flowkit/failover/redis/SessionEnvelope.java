package io.github.huahill.flowkit.failover.redis;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Versioned binary envelope for Vaadin Flow sessions stored in Redis.
 *
 * <p>The magic header and deployment schema version are checked before Java deserialization so
 * rolling upgrades across incompatible releases degrade safely without running
 * {@link ObjectInputStream} against mismatched classes.</p>
 */
public final class SessionEnvelope {
    private static final int MAGIC = 0x464B5331; // "FKS1"
    private static final int FORMAT_VERSION = 1;

    private SessionEnvelope() {
    }

    public record SessionSnapshot(
            String id,
            long creationTime,
            long lastAccessedTime,
            int maxInactiveIntervalSeconds,
            Map<String, Object> attributes) {
    }

    public enum DecodeStatus {
        LOADED,
        INCOMPATIBLE
    }

    public record DecodeResult(DecodeStatus status, SessionSnapshot snapshot) {
        public static DecodeResult loaded(SessionSnapshot snapshot) {
            return new DecodeResult(DecodeStatus.LOADED, snapshot);
        }

        public static DecodeResult incompatible() {
            return new DecodeResult(DecodeStatus.INCOMPATIBLE, null);
        }
    }

    public static byte[] encode(String version, SessionSnapshot snapshot) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var data = new DataOutputStream(out)) {
            data.writeInt(MAGIC);
            data.writeInt(FORMAT_VERSION);
            data.writeUTF(version);
            data.writeUTF(snapshot.id());
            data.writeLong(snapshot.creationTime());
            data.writeLong(snapshot.lastAccessedTime());
            data.writeInt(snapshot.maxInactiveIntervalSeconds());
            var payload = new ByteArrayOutputStream();
            try (var oos = new ObjectOutputStream(payload)) {
                oos.writeObject(new LinkedHashMap<>(snapshot.attributes()));
            }
            byte[] payloadBytes = payload.toByteArray();
            data.writeInt(payloadBytes.length);
            data.write(payloadBytes);
        }
        return out.toByteArray();
    }

    public static DecodeResult decode(String expectedVersion, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return DecodeResult.incompatible();
        }
        try (var data = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (data.readInt() != MAGIC || data.readInt() != FORMAT_VERSION) {
                return DecodeResult.incompatible();
            }
            String version = data.readUTF();
            if (!expectedVersion.equals(version)) {
                return DecodeResult.incompatible();
            }
            String id = data.readUTF();
            long creationTime = data.readLong();
            long lastAccessedTime = data.readLong();
            int maxInactive = data.readInt();
            int length = data.readInt();
            if (length < 0 || length > bytes.length) {
                return DecodeResult.incompatible();
            }
            byte[] payloadBytes = data.readNBytes(length);
            if (payloadBytes.length != length) {
                return DecodeResult.incompatible();
            }
            Object restored;
            try (var ois = new ObjectInputStream(new ByteArrayInputStream(payloadBytes))) {
                restored = ois.readObject();
            }
            if (!(restored instanceof Map<?, ?> rawMap)) {
                return DecodeResult.incompatible();
            }
            var attributes = new LinkedHashMap<String, Object>();
            for (var entry : rawMap.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    return DecodeResult.incompatible();
                }
                attributes.put(key, entry.getValue());
            }
            return DecodeResult.loaded(new SessionSnapshot(id, creationTime, lastAccessedTime, maxInactive, attributes));
        } catch (IOException | ClassNotFoundException | RuntimeException incompatible) {
            return DecodeResult.incompatible();
        }
    }
}
