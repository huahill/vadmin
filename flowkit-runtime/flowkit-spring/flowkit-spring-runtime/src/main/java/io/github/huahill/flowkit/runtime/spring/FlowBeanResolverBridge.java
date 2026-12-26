package io.github.huahill.flowkit.runtime.spring;

import com.vaadin.flow.server.VaadinServletRequest;
import io.github.huahill.flowkit.flow.bean.FlowBeanLookup;
import io.github.huahill.flowkit.flow.bean.FlowBeanResolver;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.web.context.support.WebApplicationContextUtils;

/**
 * Spring adapter that registers an {@link ApplicationContext}-backed {@link FlowBeanLookup}
 * (plus Vaadin {@code ServletContext} web-context resolution) with {@link FlowBeanResolver}
 * while the Spring context is active and clears it cleanly on shutdown.
 */
public final class FlowBeanResolverBridge implements ApplicationContextAware, DisposableBean {

    private AutoCloseable lookupBinding;
    private AutoCloseable requestLookupBinding;

    /** Adapts a Spring {@link ApplicationContext} into a runtime-neutral {@link FlowBeanLookup}. */
    public static FlowBeanLookup lookup(ApplicationContext context) {
        Objects.requireNonNull(context, "context");
        return new FlowBeanLookup() {
            @Override
            public <T> Optional<T> find(Class<T> beanType) {
                return Optional.ofNullable(context.getBeanProvider(beanType).getIfAvailable());
            }
        };
    }

    /** Binds a Spring {@link ApplicationContext} to {@link FlowBeanResolver} for tests or standalone callers. */
    public static AutoCloseable bind(ApplicationContext context) {
        return FlowBeanResolver.bind(lookup(context));
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.lookupBinding = FlowBeanResolver.bind(lookup(applicationContext));
        this.requestLookupBinding = FlowBeanResolver.bindRequestLookup(
                FlowBeanResolverBridge::resolveFromCurrentVaadinRequest);
    }

    @Override
    public void destroy() throws Exception {
        if (lookupBinding != null) {
            lookupBinding.close();
            lookupBinding = null;
        }
        if (requestLookupBinding != null) {
            requestLookupBinding.close();
            requestLookupBinding = null;
        }
    }

    private static FlowBeanLookup resolveFromCurrentVaadinRequest() {
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        if (request == null) {
            return null;
        }
        var httpRequest = request.getHttpServletRequest();
        if (httpRequest == null || httpRequest.getServletContext() == null) {
            return null;
        }
        var webContext = WebApplicationContextUtils.getWebApplicationContext(httpRequest.getServletContext());
        return webContext == null ? null : lookup(webContext);
    }
}
