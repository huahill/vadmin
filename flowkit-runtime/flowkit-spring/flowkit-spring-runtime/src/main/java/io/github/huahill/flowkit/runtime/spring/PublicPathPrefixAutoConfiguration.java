package io.github.huahill.flowkit.runtime.spring;

import io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter;
import jakarta.servlet.DispatcherType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Registers {@link PublicPathPrefixFilter} outside Spring Security and just inside Spring Boot's
 * {@code ForwardedHeaderFilter}. Remains inert when {@code flowkit.web.public-path-prefix.path}
 * and {@code header-name} are empty or disabled.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(PublicPathPrefixProperties.class)
public class PublicPathPrefixAutoConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(PublicPathPrefixAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(name = "flowkitPublicPathPrefixFilter")
    FilterRegistrationBean<PublicPathPrefixFilter> flowkitPublicPathPrefixFilter(
            PublicPathPrefixProperties properties) {
        String normalized = properties.isEnabled() ? PublicPathPrefixFilter.normalize(properties.getPath()) : "";
        String headerName = properties.getHeaderName() == null ? "" : properties.getHeaderName().trim();
        if (!properties.isEnabled() || (normalized.isEmpty() && headerName.isEmpty())) {
            LOG.debug("FlowKit public path prefix rewriting is inactive");
        } else {
            LOG.info("FlowKit public path prefix active (path='{}', header='{}')", normalized, headerName);
        }
        FilterRegistrationBean<PublicPathPrefixFilter> registration =
                new FilterRegistrationBean<>(new PublicPathPrefixFilter(
                        properties.isEnabled(),
                        properties.getPath(),
                        properties.getHeaderName(),
                        properties.isRewriteRedirects(),
                        properties.isRewriteCookies()));
        registration.setOrder(PublicPathPrefixFilter.FILTER_ORDER);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        return registration;
    }

    /**
     * Container-managed session cookies are created after the filter chain returns, so configure
     * the servlet container session cookie path at startup when a static prefix is active.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @ConditionalOnMissingBean(name = "flowkitPublicPathPrefixSessionCookiePath")
    ServletContextInitializer flowkitPublicPathPrefixSessionCookiePath(PublicPathPrefixProperties properties) {
        String normalized = properties.isEnabled() && properties.isRewriteSessionCookiePath()
                ? PublicPathPrefixFilter.normalize(properties.getPath())
                : "";
        return servletContext -> {
            if (!normalized.isEmpty()) {
                servletContext.getSessionCookieConfig().setPath(normalized);
            }
        };
    }
}
