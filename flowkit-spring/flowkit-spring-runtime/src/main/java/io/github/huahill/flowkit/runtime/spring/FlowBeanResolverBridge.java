package io.github.huahill.flowkit.runtime.spring;

import com.vaadin.flow.server.VaadinServletRequest;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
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

    private FlowBeanLookup activeLookup;
    private Supplier<FlowBeanLookup> requestLookupSupplier;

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
        this.activeLookup = lookup(applicationContext);
        this.requestLookupSupplier = FlowBeanResolverBridge::resolveFromCurrentVaadinRequest;
        FlowBeanResolver.setLookup(activeLookup);
        FlowBeanResolver.setRequestLookupSupplier(requestLookupSupplier);
    }

    @Override
    public void destroy() {
        if (activeLookup != null) {
            FlowBeanResolver.clearLookup(activeLookup);
        }
        if (requestLookupSupplier != null) {
            FlowBeanResolver.clearRequestLookupSupplier(requestLookupSupplier);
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
