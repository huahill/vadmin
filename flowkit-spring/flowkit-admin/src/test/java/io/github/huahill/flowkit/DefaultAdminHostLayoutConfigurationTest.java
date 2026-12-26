package io.github.huahill.flowkit;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaadin.flow.component.applayout.AppLayout;
import io.github.huahill.flowkit.flow.navigation.AdminHostLayout;
import io.github.huahill.flowkit.flow.navigation.AdminMessageBundle;
import io.github.huahill.flowkit.shell.AdminShellProperties;
import io.github.huahill.flowkit.views.DefaultMainLayout;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class DefaultAdminHostLayoutConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DefaultAdminHostLayoutConfiguration.class));

    @Test
    void providesTheDefaultHostLayoutWhenTheConsumerDoesNotProvideOne() {
        context.run(application -> assertThat(application.getBean(AdminHostLayout.class).layoutType())
                .isEqualTo(DefaultMainLayout.class));
    }

    @Test
    void backsOffWhenTheConsumerProvidesItsOwnHostLayout() {
        context.withUserConfiguration(ConsumerHostConfiguration.class).run(application ->
                assertThat(application.getBean(AdminHostLayout.class).layoutType()).isEqualTo(ConsumerLayout.class));
    }

    @Test
    void contributesTranslationsNeededByTheDefaultShellIndependentlyOfLocalIam() {
        context.run(application -> assertThat(application.getBean("defaultShellMessageBundle", AdminMessageBundle.class))
                .isEqualTo(new AdminMessageBundle("system", "i18n.system")));
    }

    @Test
    void bindsTheWorkplaceNavigationSetting() {
        context.withPropertyValues("flowkit.shell.workplace-enabled=false").run(application ->
                assertThat(application.getBean(AdminShellProperties.class).isWorkplaceEnabled()).isFalse());
    }

    @Test
    void registersTheStarterPackageForVaadinDiscovery() {
        assertThat(DefaultAdminHostLayoutConfiguration.class.getAnnotation(AutoConfigurationPackage.class)).isNotNull();
    }

    @Configuration(proxyBeanMethods = false)
    static class ConsumerHostConfiguration {
        @Bean
        AdminHostLayout consumerHostLayout() {
            return new AdminHostLayout(ConsumerLayout.class);
        }
    }

    static class ConsumerLayout extends AppLayout {
    }
}
