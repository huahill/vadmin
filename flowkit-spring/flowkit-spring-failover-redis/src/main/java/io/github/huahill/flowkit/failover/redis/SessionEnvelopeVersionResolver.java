package io.github.huahill.flowkit.failover.redis;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;

/**
 * Resolves the effective session envelope schema version from configuration and standard
 * build/VCS metadata files ({@code META-INF/build-info.properties}, {@code git.properties}).
 *
 * <p>Core resolution uses plain JDK {@link Properties} and {@link ClassLoader} lookup so it
 * stays decoupled from any single runtime framework; Spring Boot {@link BuildProperties} and
 * {@link GitProperties} beans are accepted as optional overrides when present.</p>
 */
final class SessionEnvelopeVersionResolver {

    /**
     * Spring Boot 4 / Maven reproducible-build sentinel timestamp when no explicit build time
     * is configured; identical across builds and therefore not a usable per-build discriminator.
     */
    static final Instant REPRODUCIBLE_BUILD_SENTINEL = Instant.parse("1980-02-01T00:00:00Z");

    private static final String BUILD_INFO_RESOURCE = "META-INF/build-info.properties";
    private static final String GIT_PROPERTIES_RESOURCE = "git.properties";

    record ResolvedVersion(String effectiveVersion, boolean autoMode, boolean fellBackToDefault) {
    }

    private SessionEnvelopeVersionResolver() {
    }

    static ResolvedVersion resolve(String configuredVersion,
                                   BuildProperties buildProperties,
                                   GitProperties gitProperties) {
        String trimmed = configuredVersion == null ? "" : configuredVersion.trim();
        if (!SessionFailoverProperties.AUTO_VERSION.equalsIgnoreCase(trimmed)) {
            return new ResolvedVersion(trimmed, false, false);
        }

        String buildVersion = buildProperties == null ? null : trimToNull(buildProperties.getVersion());
        Instant buildTime = buildProperties == null ? null : buildProperties.getTime();
        String gitCommit = extractGitCommit(gitProperties);

        if (buildVersion == null && buildTime == null && gitCommit == null) {
            return resolveFromClasspath(trimmed, Thread.currentThread().getContextClassLoader());
        }
        return resolveMetadata(buildVersion, buildTime, gitCommit);
    }

    static ResolvedVersion resolveFromClasspath(String configuredVersion, ClassLoader classLoader) {
        String trimmed = configuredVersion == null ? "" : configuredVersion.trim();
        if (!SessionFailoverProperties.AUTO_VERSION.equalsIgnoreCase(trimmed)) {
            return new ResolvedVersion(trimmed, false, false);
        }
        ClassLoader loader = classLoader != null ? classLoader : SessionEnvelopeVersionResolver.class.getClassLoader();
        Properties buildProps = loadProperties(loader, BUILD_INFO_RESOURCE);
        Properties gitProps = loadProperties(loader, GIT_PROPERTIES_RESOURCE);

        String buildVersion = trimToNull(buildProps.getProperty("build.version"));
        Instant buildTime = parseInstant(buildProps.getProperty("build.time"));
        String gitCommit = trimToNull(gitProps.getProperty("git.commit.id.abbrev"));
        if (gitCommit == null) {
            gitCommit = abbreviateCommit(trimToNull(gitProps.getProperty("git.commit.id")));
        }
        return resolveMetadata(buildVersion, buildTime, gitCommit);
    }

    static ResolvedVersion resolveMetadata(String buildVersion, Instant buildTime, String gitCommit) {
        String cleanVersion = trimToNull(buildVersion);
        Instant usableTime = isUsableBuildTime(buildTime) ? buildTime : null;
        String cleanCommit = trimToNull(gitCommit);

        // A bare -SNAPSHOT version without a real build timestamp or git commit stays identical
        // across rebuilds; fall back so startup logs clearly flag that auto-versioning is inactive.
        boolean snapshotWithoutDiscriminator = cleanVersion != null
                && cleanVersion.toUpperCase(Locale.ROOT).endsWith("-SNAPSHOT")
                && usableTime == null
                && cleanCommit == null;
        if (snapshotWithoutDiscriminator) {
            return new ResolvedVersion(SessionFailoverProperties.FALLBACK_VERSION, true, true);
        }

        List<String> parts = new ArrayList<>(3);
        if (cleanVersion != null) {
            parts.add(cleanVersion);
        }
        if (usableTime != null) {
            parts.add(usableTime.toString());
        }
        if (cleanCommit != null) {
            parts.add(cleanCommit);
        }
        if (parts.isEmpty()) {
            return new ResolvedVersion(SessionFailoverProperties.FALLBACK_VERSION, true, true);
        }
        return new ResolvedVersion("auto:" + String.join("@", parts), true, false);
    }

    private static boolean isUsableBuildTime(Instant buildTime) {
        return buildTime != null && !REPRODUCIBLE_BUILD_SENTINEL.equals(buildTime);
    }

    private static String extractGitCommit(GitProperties gitProperties) {
        if (gitProperties == null) {
            return null;
        }
        String commit = trimToNull(gitProperties.getShortCommitId());
        return commit != null ? commit : abbreviateCommit(trimToNull(gitProperties.getCommitId()));
    }

    private static String abbreviateCommit(String commitId) {
        if (commitId == null) {
            return null;
        }
        return commitId.length() > 7 ? commitId.substring(0, 7) : commitId;
    }

    private static Properties loadProperties(ClassLoader loader, String resource) {
        var props = new Properties();
        if (loader == null) {
            return props;
        }
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException ignored) {
            // Treat unreadable optional metadata as absent.
        }
        return props;
    }

    private static Instant parseInstant(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                return Instant.ofEpochMilli(Long.parseLong(trimmed));
            } catch (NumberFormatException ignoredAgain) {
                return null;
            }
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
