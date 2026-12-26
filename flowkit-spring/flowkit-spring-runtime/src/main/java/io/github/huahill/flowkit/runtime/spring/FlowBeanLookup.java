package io.github.huahill.flowkit.runtime.spring;

import java.util.Optional;

/**
 * Runtime-neutral bean lookup SPI used by {@link FlowBeanResolver} to re-resolve transient
 * collaborators on Vaadin Flow views after session deserialization.
 *
 * <p>Spring Boot registers an {@code ApplicationContext}-backed implementation via
 * {@link FlowBeanResolverBridge}; other runtimes (for example Quarkus or Helidon CDI) can
 * supply their own {@link FlowBeanLookup} without pulling in Spring.</p>
 */
@FunctionalInterface
public interface FlowBeanLookup {

    /** Returns a matching bean instance when available in the active runtime container. */
    <T> Optional<T> find(Class<T> beanType);
}
