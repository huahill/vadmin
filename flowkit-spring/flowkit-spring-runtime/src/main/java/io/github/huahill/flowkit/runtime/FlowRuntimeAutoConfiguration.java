package io.github.huahill.flowkit.runtime;

import io.github.huahill.flowkit.runtime.aot.FlowRouteAotProcessor;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolverBridge;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Core lightweight FlowKit runtime auto-configuration shared by both frontend-only and admin
 * applications. Carries zero Admin shell, Security, JPA, or Redis dependencies.
 */
@AutoConfiguration
public class FlowRuntimeAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    static FlowRouteAotProcessor flowkitRouteAotProcessor() {
        return new FlowRouteAotProcessor();
    }

    @Bean
    @ConditionalOnMissingBean
    FlowBeanResolverBridge flowkitBeanResolverBridge() {
        return new FlowBeanResolverBridge();
    }
}
