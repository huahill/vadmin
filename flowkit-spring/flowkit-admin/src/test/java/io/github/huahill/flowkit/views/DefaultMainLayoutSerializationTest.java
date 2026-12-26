package io.github.huahill.flowkit.views;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.server.VaadinSession;
import io.github.huahill.flowkit.brand.AdminBrandProperties;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUser;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.flow.navigation.AdminModuleRegistry;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolverBridge;
import io.github.huahill.flowkit.shell.AdminShellProperties;
import io.github.huahill.flowkit.springflow.i18n.AdminLocalePreference;
import io.github.huahill.flowkit.springflow.i18n.CompositeAdminI18NProvider;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.support.StaticApplicationContext;

class DefaultMainLayoutSerializationTest {
    private UI ui;

    @BeforeEach
    void setUp() {
        ui = new UI();
        ui.getInternals().setSession(mock(VaadinSession.class, Mockito.RETURNS_DEEP_STUBS));
        UI.setCurrent(ui);
    }

    @AfterEach
    void tearDown() {
        UI.setCurrent(null);
    }

    @Test
    void serializesUnauthenticatedAndAuthenticatedLayoutsWithoutRetainingSpringServices() throws Exception {
        var unauthenticated = new DefaultMainLayout(
                new AdminModuleRegistry(List.of()),
                Optional::empty,
                new PermitAllAuthorizationService(),
                new AdminLocalePreference(),
                new CompositeAdminI18NProvider(List.of()),
                new AdminBrandProperties(),
                new AdminShellProperties());

        assertThat(roundTrip(unauthenticated)).isInstanceOf(DefaultMainLayout.class);

        var actor = new CurrentUser(UUID.randomUUID(), "admin", Set.of(), 0);
        // Wrap a non-serializable object inside the provider to ensure it is never serialized into the session.
        var nonSerializableHolder = new Object();
        CurrentUserProvider nonSerializableProvider = () -> {
            nonSerializableHolder.hashCode();
            return Optional.of(actor);
        };
        var authenticated = new DefaultMainLayout(
                new AdminModuleRegistry(List.of()),
                nonSerializableProvider,
                new PermitAllAuthorizationService(),
                new AdminLocalePreference(),
                new CompositeAdminI18NProvider(List.of()),
                new AdminBrandProperties(),
                new AdminShellProperties());

        DefaultMainLayout restored = roundTrip(authenticated);
        var context = new StaticApplicationContext();
        context.getBeanFactory().registerSingleton("modules", new AdminModuleRegistry(List.of()));
        context.getBeanFactory().registerSingleton("auth", new PermitAllAuthorizationService());
        context.getBeanFactory().registerSingleton("localePreference", new AdminLocalePreference());
        context.getBeanFactory().registerSingleton("i18n", new CompositeAdminI18NProvider(List.of()));
        context.getBeanFactory().registerSingleton("shell", new AdminShellProperties());
        context.refresh();

        try (var ignored = FlowBeanResolverBridge.bind(context)) {
            restored.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restored.isDrawerOpened()).isTrue();
        } finally {
            context.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T roundTrip(T instance) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(bytes)) {
            output.writeObject(instance);
        }
        assertThat(bytes.size()).isPositive();
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (T) input.readObject();
        }
    }

    private static final class PermitAllAuthorizationService implements AuthorizationService {
        @Override
        public boolean hasPermission(CurrentUser user, PermissionCode permission) {
            return true;
        }

        @Override
        public void requirePermission(CurrentUser user, PermissionCode permission) {
        }
    }
}
