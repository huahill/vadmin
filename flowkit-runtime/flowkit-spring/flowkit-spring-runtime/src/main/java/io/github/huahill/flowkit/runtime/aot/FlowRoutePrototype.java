package io.github.huahill.flowkit.runtime.aot;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AliasFor;
import org.springframework.stereotype.Component;

/**
 * Stereotype for standalone Vaadin Flow {@code @Route} views (for example
 * {@code @Route(value = "...", autoLayout = false)}) with constructor-injected Spring dependencies.
 *
 * <p>Registers the view as a {@code prototype}-scoped Spring bean so Spring Boot AOT generates
 * direct constructor wiring instead of relying on runtime reflective autowiring through
 * {@code AutowireCapableBeanFactory}.</p>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public @interface FlowRoutePrototype {

    @AliasFor(annotation = Component.class)
    String value() default "";
}
