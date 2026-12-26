package io.github.huahill.flowkit.runtime.aot;

import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.Route;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotContribution;
import org.springframework.beans.factory.aot.BeanFactoryInitializationAotProcessor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * Spring Boot AOT processor for Vaadin Flow {@link Route} and {@link Layout} beans.
 *
 * <ul>
 *   <li>Verifies that Spring-registered {@code @Route} and {@code @Layout} beans use
 *       {@code prototype} scope (or a custom UI/Vaadin scope) rather than {@code singleton},
 *       preventing shared-component state corruption under AOT composition roots.</li>
 *   <li>Registers {@link MemberCategory#INVOKE_PUBLIC_CONSTRUCTORS} reflection hints for every
 *       discovered {@code @Route} and {@code @Layout} bean class so Vaadin instantiation remains
 *       safe in AOT and native builds.</li>
 * </ul>
 */
public final class FlowRouteAotProcessor implements BeanFactoryInitializationAotProcessor {

    @Override
    public BeanFactoryInitializationAotContribution processAheadOfTime(
            ConfigurableListableBeanFactory beanFactory) {
        Set<Class<?>> routeClasses = new LinkedHashSet<>();
        for (String beanName : beanFactory.getBeanDefinitionNames()) {
            Class<?> beanType = beanFactory.getType(beanName, false);
            if (beanType == null || !isFlowRouteOrLayout(beanType)) {
                continue;
            }
            BeanDefinition definition = beanFactory.getBeanDefinition(beanName);
            String scope = definition.getScope();
            if (scope == null || scope.isEmpty() || BeanDefinition.SCOPE_SINGLETON.equals(scope)) {
                throw new IllegalStateException(
                        "Vaadin Flow @Route/@Layout bean '" + beanName + "' (" + beanType.getName()
                                + ") must not be singleton-scoped. Annotate it with @FlowRoutePrototype "
                                + "or @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE) for Spring Boot AOT safety.");
            }
            routeClasses.add(beanType);
        }
        if (routeClasses.isEmpty()) {
            return null;
        }
        return (generationContext, beanFactoryInitializationCode) -> {
            var reflection = generationContext.getRuntimeHints().reflection();
            for (Class<?> routeClass : routeClasses) {
                reflection.registerType(routeClass, MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS);
            }
        };
    }

    static boolean isFlowRouteOrLayout(Class<?> candidate) {
        return AnnotatedElementUtils.hasAnnotation(candidate, Route.class)
                || AnnotatedElementUtils.hasAnnotation(candidate, Layout.class);
    }
}
