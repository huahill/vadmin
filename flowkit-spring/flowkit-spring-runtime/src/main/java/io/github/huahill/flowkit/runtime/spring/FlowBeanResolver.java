package io.github.huahill.flowkit.runtime.spring;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Runtime-neutral bean resolver for Vaadin Flow views after session deserialization so views can
 * keep service dependencies {@code transient} instead of serializing container proxies into Redis.
 */
public final class FlowBeanResolver {

    private static final AtomicReference<FlowBeanLookup> ACTIVE_LOOKUP = new AtomicReference<>();
    private static final AtomicReference<Supplier<FlowBeanLookup>> REQUEST_LOOKUP_SUPPLIER = new AtomicReference<>();

    private FlowBeanResolver() {
    }

    /** Registers the active {@link FlowBeanLookup} and returns a handle that restores the previous lookup on close. */
    public static AutoCloseable bind(FlowBeanLookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        FlowBeanLookup previous = ACTIVE_LOOKUP.getAndSet(lookup);
        return () -> ACTIVE_LOOKUP.compareAndSet(lookup, previous);
    }

    /** Registers an optional per-request lookup supplier (for example ServletContext-backed web container lookup). */
    public static AutoCloseable bindRequestLookup(Supplier<FlowBeanLookup> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        Supplier<FlowBeanLookup> previous = REQUEST_LOOKUP_SUPPLIER.getAndSet(supplier);
        return () -> REQUEST_LOOKUP_SUPPLIER.compareAndSet(supplier, previous);
    }

    static void setLookup(FlowBeanLookup lookup) {
        ACTIVE_LOOKUP.set(lookup);
    }

    static void clearLookup(FlowBeanLookup lookup) {
        ACTIVE_LOOKUP.compareAndSet(lookup, null);
    }

    static void setRequestLookupSupplier(Supplier<FlowBeanLookup> supplier) {
        REQUEST_LOOKUP_SUPPLIER.set(supplier);
    }

    static void clearRequestLookupSupplier(Supplier<FlowBeanLookup> supplier) {
        REQUEST_LOOKUP_SUPPLIER.compareAndSet(supplier, null);
    }

    /** Resolves a required bean from the current request lookup or active container lookup. */
    public static <T> T resolve(Class<T> beanType) {
        Objects.requireNonNull(beanType, "beanType");
        FlowBeanLookup lookup = locateLookup();
        if (lookup == null) {
            throw new IllegalStateException("No active FlowBeanLookup available to resolve "
                    + beanType.getName() + " after deserialization");
        }
        return lookup.find(beanType).orElseThrow(() -> new IllegalStateException(
                "No bean of type " + beanType.getName() + " available after deserialization"));
    }

    /** Resolves an optional bean if an active lookup and matching bean exist. */
    public static <T> Optional<T> resolveIfPresent(Class<T> beanType) {
        Objects.requireNonNull(beanType, "beanType");
        FlowBeanLookup lookup = locateLookup();
        if (lookup == null) {
            return Optional.empty();
        }
        return lookup.find(beanType);
    }

    private static FlowBeanLookup locateLookup() {
        Supplier<FlowBeanLookup> supplier = REQUEST_LOOKUP_SUPPLIER.get();
        if (supplier != null) {
            FlowBeanLookup requestLookup = supplier.get();
            if (requestLookup != null) {
                return requestLookup;
            }
        }
        return ACTIVE_LOOKUP.get();
    }
}
