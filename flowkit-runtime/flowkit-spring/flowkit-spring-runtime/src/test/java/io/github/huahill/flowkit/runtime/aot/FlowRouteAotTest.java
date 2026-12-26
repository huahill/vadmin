package io.github.huahill.flowkit.runtime.aot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.SpringInstantiator;
import io.github.huahill.flowkit.runtime.spring.FlowRuntimeAutoConfiguration;
import io.github.huahill.flowkit.flow.bean.FlowBeanResolver;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.aot.generate.DefaultGenerationContext;
import org.springframework.aot.generate.InMemoryGeneratedFiles;
import org.springframework.aot.generate.NameGenerator;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.context.aot.ApplicationContextAotGenerator;
import org.springframework.javapoet.ClassName;

class FlowRouteAotTest {

    @Test
    void supportsStandaloneParameterizedRoutePrototypeBeansInSpringBootAot() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(FlowRuntimeAutoConfiguration.class, StandaloneRoutesConfig.class, StereotypeRouteView.class);
            var generationContext = new DefaultGenerationContext(
                    new NameGenerator(ClassName.get(FlowRouteAotTest.class)),
                    new InMemoryGeneratedFiles());

            new ApplicationContextAotGenerator().processAheadOfTime(context, generationContext);

            assertThat(RuntimeHintsPredicates.reflection()
                    .onType(FactoryStandaloneRouteView.class)
                    .withMemberCategory(MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS))
                    .accepts(generationContext.getRuntimeHints());
            assertThat(RuntimeHintsPredicates.reflection()
                    .onType(StereotypeRouteView.class)
                    .withMemberCategory(MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS))
                    .accepts(generationContext.getRuntimeHints());
        }

        // Verify live prototype instantiation (including Vaadin SpringInstantiator) produces distinct view instances.
        try (var live = new AnnotationConfigApplicationContext(
                FlowRuntimeAutoConfiguration.class, StandaloneRoutesConfig.class, StereotypeRouteView.class)) {
            var instantiator = new SpringInstantiator(null, live);
            var first = instantiator.getOrCreate(FactoryStandaloneRouteView.class);
            var second = instantiator.getOrCreate(FactoryStandaloneRouteView.class);
            assertThat(first).isNotSameAs(second);
            assertThat(first.greeting()).isEqualTo("hello:flowkit");

            var stereoFirst = instantiator.getOrCreate(StereotypeRouteView.class);
            var stereoSecond = instantiator.getOrCreate(StereotypeRouteView.class);
            assertThat(stereoFirst).isNotSameAs(stereoSecond);
            assertThat(stereoFirst.greeting()).isEqualTo("hello:stereotype");

            // Verify transient service re-resolution via FlowBeanResolver after Java serialization round-trip.
            var buffer = new ByteArrayOutputStream();
            try (var oos = new ObjectOutputStream(buffer)) {
                oos.writeObject(first);
            }
            FactoryStandaloneRouteView restored;
            try (var ois = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
                restored = (FactoryStandaloneRouteView) ois.readObject();
            }
            assertThat(restored.greeting()).isEqualTo("hello:flowkit");
        }
    }

    @Test
    void rejectsSingletonScopedRouteBeansDuringAotProcessing() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(FlowRuntimeAutoConfiguration.class, BadSingletonRouteConfig.class);
            var generationContext = new DefaultGenerationContext(
                    new NameGenerator(ClassName.get(FlowRouteAotTest.class)),
                    new InMemoryGeneratedFiles());

            assertThatThrownBy(() -> new ApplicationContextAotGenerator().processAheadOfTime(context, generationContext))
                    .isInstanceOf(org.springframework.beans.factory.aot.AotProcessingException.class)
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("must not be singleton-scoped")
                    .hasMessageContaining(FactoryStandaloneRouteView.class.getName());
        }
    }

    interface GreetingService {
        String greet(String target);
    }

    @Configuration(proxyBeanMethods = false)
    static class StandaloneRoutesConfig {
        @Bean
        GreetingService greetingService() {
            return target -> "hello:" + target;
        }

        @Bean
        @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
        FactoryStandaloneRouteView factoryStandaloneRouteView(GreetingService greetings) {
            return new FactoryStandaloneRouteView(greetings, "flowkit");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class BadSingletonRouteConfig {
        @Bean
        GreetingService greetingService() {
            return target -> "hello:" + target;
        }

        @Bean
        FactoryStandaloneRouteView accidentallySingletonRouteView(GreetingService greetings) {
            return new FactoryStandaloneRouteView(greetings, "bad");
        }
    }

    @Route(value = "standalone-factory", autoLayout = false)
    public static final class FactoryStandaloneRouteView extends Div {
        private transient GreetingService greetings;
        private final String target;

        public FactoryStandaloneRouteView(GreetingService greetings, String target) {
            this.greetings = greetings;
            this.target = target;
        }

        String greeting() {
            if (greetings == null) {
                greetings = FlowBeanResolver.resolve(GreetingService.class);
            }
            return greetings.greet(target);
        }
    }

    @Route(value = "standalone-stereotype", autoLayout = false)
    @FlowRoutePrototype
    public static final class StereotypeRouteView extends Div {
        private final transient GreetingService greetings;

        public StereotypeRouteView(GreetingService greetings) {
            this.greetings = greetings;
        }

        String greeting() {
            GreetingService service = greetings != null ? greetings : FlowBeanResolver.resolve(GreetingService.class);
            return service.greet("stereotype");
        }
    }
}
