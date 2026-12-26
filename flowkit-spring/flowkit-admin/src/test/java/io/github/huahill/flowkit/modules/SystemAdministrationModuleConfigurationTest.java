package io.github.huahill.flowkit.modules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.huahill.flowkit.administration.ExternalGrantService;
import io.github.huahill.flowkit.contracts.audit.AuditSink;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.ExternalDirectory;
import io.github.huahill.flowkit.platform.access.ExternalGrantStore;
import io.github.huahill.flowkit.views.AuditView;
import io.github.huahill.flowkit.views.PermissionsView;
import io.github.huahill.flowkit.views.RolesView;
import io.github.huahill.flowkit.views.UsersView;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SystemAdministrationModuleConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SystemAdministrationModuleConfiguration.class));

    @Test
    void contributesAllSystemPagesAndTheirDeclaredPermissions() {
        var module = new SystemAdministrationModuleConfiguration().systemAdministration();

        assertThat(module.moduleId()).isEqualTo("system");
        assertThat(module.pages()).extracting(page -> page.route())
                .containsExactly("users", "roles", "permissions", "audit");
        assertThat(module.pages()).extracting(page -> page.viewType().getName())
                .containsExactly(UsersView.class.getName(), RolesView.class.getName(), PermissionsView.class.getName(),
                        AuditView.class.getName());
        assertThat(module.permissions()).contains(
                UsersView.REQUIRED_PERMISSION, RolesView.REQUIRED_PERMISSION,
                PermissionsView.REQUIRED_PERMISSION, AuditView.REQUIRED_PERMISSION);
        assertThat(module.permissions()).contains(
                io.github.huahill.flowkit.contracts.auth.PermissionCode.of("system:role:create"),
                io.github.huahill.flowkit.contracts.auth.PermissionCode.of("system:user:roles"));
        assertThat(module.messageBundles()).extracting(bundle -> bundle.baseName()).containsExactly("i18n.system");
    }

    @Test
    void backsOffWhenTheHostUsesExternalIdentityManagement() {
        context.withPropertyValues("flowkit.local-iam.enabled=false")
                .run(application -> assertThat(application).doesNotHaveBean("systemAdministration"));
    }

    @Test
    void supportsSystemPagesWithHostProvidedIdentityStorage() {
        context.withPropertyValues("flowkit.local-iam.enabled=false", "flowkit.system-admin.enabled=true")
                .run(application -> assertThat(application).hasBean("systemAdministration"));
    }

    @Test
    void canDisableSystemPagesWithoutDisablingLocalLogin() {
        context.withPropertyValues("flowkit.system-admin.enabled=false")
                .run(application -> assertThat(application).doesNotHaveBean("systemAdministration"));
    }

    @Test
    void assemblesPermissionGrantsForHostProvidedStorage() {
        context.withPropertyValues("flowkit.local-iam.enabled=false", "flowkit.system-admin.enabled=true")
                .withBean(io.github.huahill.flowkit.platform.access.AccessControlRepository.class,
                        () -> org.mockito.Mockito.mock(io.github.huahill.flowkit.platform.access.AccessControlRepository.class))
                .withBean(io.github.huahill.flowkit.contracts.auth.AuthorizationService.class,
                        () -> org.mockito.Mockito.mock(io.github.huahill.flowkit.contracts.auth.AuthorizationService.class))
                .withBean(io.github.huahill.flowkit.contracts.audit.AuditSink.class,
                        () -> org.mockito.Mockito.mock(io.github.huahill.flowkit.contracts.audit.AuditSink.class))
                .withBean(io.github.huahill.flowkit.contracts.auth.PermissionCatalog.class,
                        () -> new io.github.huahill.flowkit.contracts.auth.PermissionCatalog(java.util.Set.of()))
                .withBean(org.springframework.transaction.PlatformTransactionManager.class,
                        () -> org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class))
                .run(application -> assertThat(application)
                        .hasSingleBean(io.github.huahill.flowkit.platform.access.GrantPermissionUseCase.class));
    }

    @Test
    void registersExternalGrantServiceWhenTheHostSuppliesADirectory() {
        externalIdentityContext()
                .withBean(ExternalDirectory.class, () -> Mockito.mock(ExternalDirectory.class))
                .run(application -> assertThat(application).hasSingleBean(ExternalGrantService.class));
    }

    @Test
    void doesNotRegisterExternalGrantServiceWithoutADirectory() {
        externalIdentityContext()
                .run(application -> assertThat(application).doesNotHaveBean(ExternalGrantService.class));
    }

    private ApplicationContextRunner externalIdentityContext() {
        return context.withPropertyValues("flowkit.local-iam.enabled=false", "flowkit.system-admin.enabled=true",
                        "flowkit.identity.mode=external")
                .withBean(ExternalGrantStore.class, () -> Mockito.mock(ExternalGrantStore.class))
                .withBean(AuthorizationService.class, () -> Mockito.mock(AuthorizationService.class))
                .withBean(AuditSink.class, () -> Mockito.mock(AuditSink.class));
    }
}
