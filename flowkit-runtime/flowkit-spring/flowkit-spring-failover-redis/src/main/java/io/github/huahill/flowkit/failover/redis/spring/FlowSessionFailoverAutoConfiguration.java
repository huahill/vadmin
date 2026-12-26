package io.github.huahill.flowkit.failover.redis.spring;

import io.github.huahill.flowkit.failover.redis.FencedRedisSessionRepository;
import io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter;
import io.github.huahill.flowkit.failover.redis.SessionEnvelopeVersionResolver;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatcher;
import io.github.huahill.flowkit.failover.redis.SessionScopeMatchers;
import io.github.huahill.flowkit.runtime.spring.PublicPathPrefixProperties;
import jakarta.servlet.DispatcherType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.info.GitProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/**
 * Runtime-switched auto-configuration for FlowKit fenced Redis session failover.
 *
 * <p>Avoids build-time conditional property annotations so AOT-compiled artifacts retain the
 * failover wiring while staying completely inert when
 * {@code flowkit.session-failover.enabled=false}. Reuses Spring Boot's standard
 * {@code spring.data.redis.*} {@link RedisConnectionFactory}.</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(SessionFailoverProperties.class)
public class FlowSessionFailoverAutoConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(FlowSessionFailoverAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    SessionScopeMatcher flowkitSessionScopeMatcher(
            SessionFailoverProperties properties,
            ObjectProvider<PublicPathPrefixProperties> publicPathPrefixProvider) {
        PublicPathPrefixProperties prefix = publicPathPrefixProvider.getIfAvailable();
        if (prefix == null) {
            return SessionScopeMatchers.fromConfig(properties);
        }
        return SessionScopeMatchers.fromConfig(
                properties, prefix.isEnabled(), prefix.getPath(), prefix.getHeaderName());
    }

    @Bean
    FailoverRuntime flowkitSessionFailoverRuntime(
            SessionFailoverProperties properties,
            ObjectProvider<RedisConnectionFactory> redisConnectionFactoryProvider,
            ObjectProvider<BuildProperties> buildPropertiesProvider,
            ObjectProvider<GitProperties> gitPropertiesProvider) {
        properties.validateWhenEnabled();
        if (!properties.isEnabled()) {
            return FailoverRuntime.disabled();
        }
        RedisConnectionFactory connectionFactory = redisConnectionFactoryProvider.getIfAvailable();
        if (connectionFactory == null) {
            throw new IllegalStateException(
                    "flowkit.session-failover.enabled=true requires Spring Boot RedisConnectionFactory "
                            + "(configure spring.data.redis.*)");
        }
        BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
        GitProperties gitProperties = gitPropertiesProvider.getIfAvailable();
        String gitCommit = gitProperties == null ? null
                : (gitProperties.getShortCommitId() != null && !gitProperties.getShortCommitId().isBlank()
                        ? gitProperties.getShortCommitId()
                        : gitProperties.getCommitId());
        var resolvedVersion = SessionEnvelopeVersionResolver.resolve(
                properties.getVersion(),
                buildProperties == null ? null : buildProperties.getVersion(),
                buildProperties == null ? null : buildProperties.getTime(),
                gitCommit);
        var repository = new FencedRedisSessionRepository(
                new SpringDataRedisSessionStoreClient(connectionFactory),
                properties,
                resolvedVersion.effectiveVersion());
        if (resolvedVersion.fellBackToDefault()) {
            LOG.info("FlowKit fenced Redis session failover enabled (mode={}, version={} "
                            + "[auto fallback: no BuildProperties/GitProperties found], keyPrefix={})",
                    properties.getMode(), resolvedVersion.effectiveVersion(), properties.getKeyPrefix());
        } else {
            LOG.info("FlowKit fenced Redis session failover enabled (mode={}, version={}, keyPrefix={})",
                    properties.getMode(), resolvedVersion.effectiveVersion(), properties.getKeyPrefix());
        }
        return FailoverRuntime.enabled(repository);
    }

    @Bean
    @ConditionalOnMissingBean(name = "flowkitSessionFailoverFilter")
    FilterRegistrationBean<FlowSessionFailoverFilter> flowkitSessionFailoverFilter(
            SessionFailoverProperties properties,
            FailoverRuntime runtime,
            SessionScopeMatcher scopeMatcher) {
        var registration = new FilterRegistrationBean<>(
                new FlowSessionFailoverFilter(properties, runtime.repository(), scopeMatcher));
        registration.setOrder(FlowSessionFailoverFilter.FILTER_ORDER);
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        return registration;
    }

    static final class FailoverRuntime implements DisposableBean {
        private final FencedRedisSessionRepository repository;

        private FailoverRuntime(FencedRedisSessionRepository repository) {
            this.repository = repository;
        }

        static FailoverRuntime disabled() {
            return new FailoverRuntime(null);
        }

        static FailoverRuntime enabled(FencedRedisSessionRepository repository) {
            return new FailoverRuntime(repository);
        }

        FencedRedisSessionRepository repository() {
            return repository;
        }

        @Override
        public void destroy() {
            if (repository != null) {
                repository.close();
            }
        }
    }
}
