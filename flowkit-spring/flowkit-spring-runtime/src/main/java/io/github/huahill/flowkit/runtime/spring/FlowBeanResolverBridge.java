package io.github.huahill.flowkit.runtime.spring;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

/**
 * Registers the Spring {@link ApplicationContext} with {@link FlowBeanResolver} while the context
 * is active and clears it cleanly on shutdown.
 */
public final class FlowBeanResolverBridge implements ApplicationContextAware, DisposableBean {

    private ApplicationContext context;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.context = applicationContext;
        FlowBeanResolver.setApplicationContext(applicationContext);
    }

    @Override
    public void destroy() {
        if (context != null) {
            FlowBeanResolver.clearApplicationContext(context);
        }
    }
}
