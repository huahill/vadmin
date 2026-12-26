package io.github.huahill.flowkit.runtime.spring;

import com.vaadin.flow.server.VaadinServletRequest;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

/**
 * Resolves Spring beans for Vaadin Flow views after session deserialization so views can keep
 * service dependencies {@code transient} instead of serializing Spring proxies into Redis.
 */
public final class FlowBeanResolver {

    private static final AtomicReference<ApplicationContext> ACTIVE_CONTEXT = new AtomicReference<>();

    private FlowBeanResolver() {
    }

    /** Registers the active Spring {@link ApplicationContext} and returns a handle that clears it on close. */
    public static AutoCloseable bind(ApplicationContext context) {
        Objects.requireNonNull(context, "context");
        ApplicationContext previous = ACTIVE_CONTEXT.getAndSet(context);
        return () -> ACTIVE_CONTEXT.compareAndSet(context, previous);
    }

    static void setApplicationContext(ApplicationContext context) {
        ACTIVE_CONTEXT.set(context);
    }

    static void clearApplicationContext(ApplicationContext context) {
        ACTIVE_CONTEXT.compareAndSet(context, null);
    }

    /** Resolves a required Spring bean from the current Vaadin web context or active application context. */
    public static <T> T resolve(Class<T> beanType) {
        Objects.requireNonNull(beanType, "beanType");
        ApplicationContext context = locateContext();
        if (context == null) {
            throw new IllegalStateException("No active Spring ApplicationContext available to resolve "
                    + beanType.getName() + " after deserialization");
        }
        return context.getBean(beanType);
    }

    /** Resolves an optional Spring bean if an active context and matching bean exist. */
    public static <T> Optional<T> resolveIfPresent(Class<T> beanType) {
        Objects.requireNonNull(beanType, "beanType");
        ApplicationContext context = locateContext();
        if (context == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(context.getBeanProvider(beanType).getIfAvailable());
    }

    private static ApplicationContext locateContext() {
        VaadinServletRequest request = VaadinServletRequest.getCurrent();
        if (request != null) {
            var httpRequest = request.getHttpServletRequest();
            if (httpRequest != null && httpRequest.getServletContext() != null) {
                var webContext = WebApplicationContextUtils.getWebApplicationContext(httpRequest.getServletContext());
                if (webContext != null) {
                    return webContext;
                }
            }
        }
        return ACTIVE_CONTEXT.get();
    }
}
