package io.github.huahill.flowkit.failover.redis.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter;
import io.github.huahill.flowkit.failover.redis.SessionEnvelope;
import io.github.huahill.flowkit.failover.redis.SessionEnvelopeVersionResolver;
import io.github.huahill.flowkit.failover.redis.SessionFailoverConfig.Mode;
import io.github.huahill.flowkit.failover.redis.SessionScope;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatcher;
import io.github.huahill.flowkit.runtime.spring.PublicPathPrefixAutoConfiguration;
import io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.mock.web.MockHttpServletRequest;

class SessionFailoverPropertiesTest {

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    PublicPathPrefixAutoConfiguration.class,
                    FlowSessionFailoverAutoConfiguration.class));

    @Test
    void defaultsToDisabledDedicatedCookieNamesAndNoForeignPassthrough() {
        var properties = new SessionFailoverProperties();
        assertThat(properties.isEnabled()).isFalse();
        assertThat(properties.getMode()).isEqualTo(Mode.ALL);
        assertThat(properties.getVersion()).isEqualTo(SessionFailoverProperties.AUTO_VERSION);
        assertThat(properties.getDefaultScope().getCookieName()).isEqualTo("FLOWKIT_SID");
        assertThat(properties.getDefaultScope().isPassthroughForeignSessions()).isFalse();
        assertThat(SessionScope.defaultScope().cookieName()).isEqualTo("FLOWKIT_SID");
        assertThat(properties.getFrontend().getCookieName()).isEqualTo("FLOWKIT_FRONT_SID");
        assertThat(properties.getFrontend().isPassthroughForeignSessions()).isFalse();
        assertThat(properties.getAdmin().getCookieName()).isEqualTo("FLOWKIT_ADMIN_SID");
        assertThat(properties.getAdmin().isPassthroughForeignSessions()).isFalse();
        assertThat(properties.getAdmin().getPathPatterns())
                .contains("/admin", "/admin/**", "/oauth2/**", "/login", "/login/**", "/logout");
        assertThat(properties.isPreferFrontendOnNoRefererCallback()).isTrue();
        assertThatCode(properties::validateWhenEnabled).doesNotThrowAnyException();

        @SuppressWarnings("unchecked")
        ObjectProvider<RedisConnectionFactory> factoryProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<BuildProperties> buildProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<GitProperties> gitProvider = mock(ObjectProvider.class);

        var config = new FlowSessionFailoverAutoConfiguration();
        var runtime = config.flowkitSessionFailoverRuntime(properties, factoryProvider, buildProvider, gitProvider);
        assertThat(runtime.repository()).isNull();
        verifyNoInteractions(factoryProvider);
    }

    @Test
    void validatesFailoverFieldsAndReusesSpringBootRedisFactoryWhenEnabled() {
        var valid = new SessionFailoverProperties();
        valid.setEnabled(true);
        assertThatCode(valid::validateWhenEnabled).doesNotThrowAnyException();

        var blankVersion = new SessionFailoverProperties();
        blankVersion.setEnabled(true);
        blankVersion.setVersion(" ");
        assertThatThrownBy(blankVersion::validateWhenEnabled).isInstanceOf(IllegalArgumentException.class);

        var badRenew = new SessionFailoverProperties();
        badRenew.setEnabled(true);
        badRenew.setLeaseDuration(Duration.ofSeconds(2));
        badRenew.setLeaseRenewInterval(Duration.ofSeconds(2));
        assertThatThrownBy(badRenew::validateWhenEnabled).isInstanceOf(IllegalArgumentException.class);

        var collidingCoexist = new SessionFailoverProperties();
        collidingCoexist.setEnabled(true);
        collidingCoexist.setMode(Mode.COEXIST);
        collidingCoexist.getAdmin().setCookieName("SAME");
        collidingCoexist.getAdmin().setSessionIdPrefix("same.");
        collidingCoexist.getFrontend().setCookieName("SAME");
        collidingCoexist.getFrontend().setSessionIdPrefix("same.");
        assertThatThrownBy(collidingCoexist::validateWhenEnabled).isInstanceOf(IllegalArgumentException.class);

        @SuppressWarnings("unchecked")
        ObjectProvider<RedisConnectionFactory> missingFactory = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<BuildProperties> emptyBuild = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<GitProperties> emptyGit = mock(ObjectProvider.class);
        var config = new FlowSessionFailoverAutoConfiguration();
        assertThatThrownBy(() -> config.flowkitSessionFailoverRuntime(valid, missingFactory, emptyBuild, emptyGit))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.data.redis");

        @SuppressWarnings("unchecked")
        ObjectProvider<RedisConnectionFactory> presentFactory = mock(ObjectProvider.class);
        when(presentFactory.getIfAvailable()).thenReturn(mock(RedisConnectionFactory.class));
        var runtime = config.flowkitSessionFailoverRuntime(valid, presentFactory, emptyBuild, emptyGit);
        try {
            assertThat(runtime.repository()).isNotNull();
            assertThat(runtime.repository().envelopeVersion()).isEqualTo(SessionFailoverProperties.FALLBACK_VERSION);
        } finally {
            runtime.destroy();
        }
    }

    @Test
    void resolvesAutoEnvelopeVersionFromBuildAndGitMetadataAndHonorsExplicitOverride() {
        var buildEntries = new Properties();
        buildEntries.setProperty("version", "1.2.3");
        buildEntries.setProperty("time", "1798287600000");
        var buildProps = new BuildProperties(buildEntries);

        var gitEntries = new Properties();
        gitEntries.setProperty("commit.id", "fc0b065c1234567890abcdef");
        var gitProps = new GitProperties(gitEntries);

        var resolvedWithBoth = SessionEnvelopeVersionResolver.resolve(
                "auto", buildProps.getVersion(), buildProps.getTime(), gitProps.getShortCommitId());
        assertThat(resolvedWithBoth.autoMode()).isTrue();
        assertThat(resolvedWithBoth.fellBackToDefault()).isFalse();
        assertThat(resolvedWithBoth.effectiveVersion())
                .startsWith("auto:1.2.3@")
                .endsWith("@fc0b065");

        var resolvedBuildOnly = SessionEnvelopeVersionResolver.resolve(
                "auto", buildProps.getVersion(), buildProps.getTime(), null);
        assertThat(resolvedBuildOnly.effectiveVersion()).startsWith("auto:1.2.3@");
        assertThat(resolvedBuildOnly.fellBackToDefault()).isFalse();

        var resolvedFallback = SessionEnvelopeVersionResolver.resolve("auto", null, null, null);
        assertThat(resolvedFallback.effectiveVersion()).isEqualTo("v1");
        assertThat(resolvedFallback.autoMode()).isTrue();
        assertThat(resolvedFallback.fellBackToDefault()).isTrue();

        // Spring Boot 4 reproducible-build sentinel timestamp (1980-02-01T00:00:00Z) on a SNAPSHOT
        // is ignored so startup does not silently pretend to have a per-build discriminator.
        var sentinelSnapshot = SessionEnvelopeVersionResolver.resolveMetadata(
                "0.0.1-SNAPSHOT", SessionEnvelopeVersionResolver.REPRODUCIBLE_BUILD_SENTINEL, null);
        assertThat(sentinelSnapshot.effectiveVersion()).isEqualTo("v1");
        assertThat(sentinelSnapshot.fellBackToDefault()).isTrue();

        // A release version without build time still provides a deterministic per-release version,
        // and a SNAPSHOT with a git commit provides a deterministic per-commit version.
        var releaseOnly = SessionEnvelopeVersionResolver.resolveMetadata(
                "1.4.0", SessionEnvelopeVersionResolver.REPRODUCIBLE_BUILD_SENTINEL, null);
        assertThat(releaseOnly.effectiveVersion()).isEqualTo("auto:1.4.0");
        assertThat(releaseOnly.fellBackToDefault()).isFalse();

        var snapshotWithGit = SessionEnvelopeVersionResolver.resolveMetadata(
                "0.0.1-SNAPSHOT", SessionEnvelopeVersionResolver.REPRODUCIBLE_BUILD_SENTINEL, "fc0b065");
        assertThat(snapshotWithGit.effectiveVersion()).isEqualTo("auto:0.0.1-SNAPSHOT@fc0b065");
        assertThat(snapshotWithGit.fellBackToDefault()).isFalse();

        var explicit = SessionEnvelopeVersionResolver.resolve(
                "v2", buildProps.getVersion(), buildProps.getTime(), gitProps.getShortCommitId());
        assertThat(explicit.effectiveVersion()).isEqualTo("v2");
        assertThat(explicit.autoMode()).isFalse();
        assertThat(explicit.fellBackToDefault()).isFalse();

        contextRunner
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withBean(BuildProperties.class, () -> buildProps)
                .withBean(GitProperties.class, () -> gitProps)
                .withPropertyValues("flowkit.session-failover.enabled=true")
                .run(context -> {
                    var runtime = context.getBean(FlowSessionFailoverAutoConfiguration.FailoverRuntime.class);
                    assertThat(runtime.repository().envelopeVersion())
                            .isEqualTo(resolvedWithBoth.effectiveVersion());
                });
    }

    @Test
    void autoConfiguresFilterAfterPublicPathPrefixAndWiresPrefixIntoScopeMatcher() {
        contextRunner
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withPropertyValues(
                        "flowkit.web.public-path-prefix.path=/rdc-ci",
                        "flowkit.session-failover.enabled=true",
                        "flowkit.session-failover.mode=COEXIST",
                        "flowkit.session-failover.admin.path-patterns[0]=/admin",
                        "flowkit.session-failover.admin.path-patterns[1]=/admin/**",
                        "flowkit.session-failover.frontend.path-patterns[0]=/admin/projects/*/environments")
                .run(context -> {
                    @SuppressWarnings("unchecked")
                    FilterRegistrationBean<FlowSessionFailoverFilter> registration =
                            context.getBean("flowkitSessionFailoverFilter", FilterRegistrationBean.class);
                    assertThat(registration.getOrder()).isGreaterThan(PublicPathPrefixFilter.FILTER_ORDER);
                    assertThat(registration.getOrder()).isLessThan(-100);

                    SessionScopeMatcher matcher = context.getBean(SessionScopeMatcher.class);
                    var frontCallback = new MockHttpServletRequest("POST", "/admin/");
                    frontCallback.setQueryString("v-r=uidl&v-uiId=0");
                    frontCallback.addHeader("Referer", "https://gateway.example/rdc-ci/admin/projects/47341/environments");
                    assertThat(matcher.match(frontCallback, "/admin/"))
                            .isPresent()
                            .get()
                            .extracting(SessionScope::name)
                            .isEqualTo("frontend");

                    var adminCallback = new MockHttpServletRequest("POST", "/admin/");
                    adminCallback.setQueryString("v-r=uidl&v-uiId=1");
                    adminCallback.addHeader("Referer", "https://gateway.example/rdc-ci/admin/users");
                    assertThat(matcher.match(adminCallback, "/admin/"))
                            .isPresent()
                            .get()
                            .extracting(SessionScope::name)
                            .isEqualTo("admin");
                });
    }

    @Test
    void sessionEnvelopeDetectsVersionMismatchAndCorruptionCleanly() throws Exception {
        var snapshot = new SessionEnvelope.SessionSnapshot(
                "fk.123", 10L, 20L, 600, java.util.Map.of("k", "v"));
        byte[] encoded = SessionEnvelope.encode("v1", snapshot);

        var ok = SessionEnvelope.decode("v1", encoded);
        assertThat(ok.status()).isEqualTo(SessionEnvelope.DecodeStatus.LOADED);
        assertThat(ok.snapshot().attributes()).containsEntry("k", "v");

        assertThat(SessionEnvelope.decode("v2", encoded).status())
                .isEqualTo(SessionEnvelope.DecodeStatus.INCOMPATIBLE);
        assertThat(SessionEnvelope.decode("v1", new byte[]{1, 2, 3}).status())
                .isEqualTo(SessionEnvelope.DecodeStatus.INCOMPATIBLE);
    }
}
