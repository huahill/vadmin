package io.huahill.flowkit.springboot;

import io.huahill.flowkit.springboot.error.CorrelationIdFilter;
import io.huahill.flowkit.springboot.error.MdcCorrelationIdProvider;
import io.huahill.flowkit.springboot.error.ProblemDetailMapper;
import io.huahill.flowkit.contracts.audit.CorrelationIdProvider;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration(proxyBeanMethods = false)
public class SpringBootErrorConfiguration {
    @Bean
    CorrelationIdProvider correlationIdProvider() {
        return new MdcCorrelationIdProvider();
    }

    @Bean
    ProblemDetailMapper problemDetailMapper(CorrelationIdProvider correlationIdProvider) {
        return new ProblemDetailMapper(correlationIdProvider);
    }

    @Bean
    FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
        var registration = new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
