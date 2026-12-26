package io.github.huahill.flowkit.views;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.server.VaadinSession;
import io.github.huahill.flowkit.administration.AdministrationQueryService;
import io.github.huahill.flowkit.administration.ExternalGrantService;
import io.github.huahill.flowkit.administration.RoleAdministrationService;
import io.github.huahill.flowkit.administration.UserAdministrationService;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUser;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.PermissionCatalog;
import io.github.huahill.flowkit.contracts.auth.SubjectId;
import io.github.huahill.flowkit.contracts.navigation.PagedQuery;
import io.github.huahill.flowkit.contracts.navigation.PagedResult;
import io.github.huahill.flowkit.flow.navigation.AdminModuleRegistry;
import io.github.huahill.flowkit.platform.access.ExternalGrantStore;
import io.github.huahill.flowkit.platform.access.GrantPermissionUseCase;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolver;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Instant;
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

/**
 * Verifies that every built-in FlowKit Admin view can be serialized with {@link ObjectOutputStream}
 * without capturing Spring services and restores cleanly via {@link FlowBeanResolver} after
 * {@link ObjectInputStream} deserialization (for example after Redis failover takeover).
 */
class SystemViewsSerializationTest {

    private UI ui;
    private final CurrentUser actor = new CurrentUser(UUID.randomUUID(), "admin", Set.of(), 0);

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
    void usersViewRoundTripsAndReResolvesServicesAfterDeserialization() throws Exception {
        var initialQueries = newNonSerializableQueries();
        var view = new UsersView(
                nonSerializableUserProvider(),
                nonSerializableAuth(),
                initialQueries,
                mock(UserAdministrationService.class),
                mock(RoleAdministrationService.class));

        UsersView restored = roundTrip(view);

        var recoveredQueries = newNonSerializableQueries();
        try (var context = newRecoveryContext(recoveredQueries, null);
             var ignored = FlowBeanResolver.bind(context)) {
            restored.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restored.getPageTitle()).contains("system.users.title");
            verify(recoveredQueries, atLeastOnce()).users(any(PagedQuery.class));
        }
    }

    @Test
    void rolesViewRoundTripsAndReResolvesServicesAfterDeserialization() throws Exception {
        var initialQueries = newNonSerializableQueries();
        var view = new RolesView(
                nonSerializableUserProvider(),
                nonSerializableAuth(),
                initialQueries,
                new PermissionCatalog(Set.of()),
                mock(GrantPermissionUseCase.class),
                mock(RoleAdministrationService.class));

        RolesView restored = roundTrip(view);

        var recoveredQueries = newNonSerializableQueries();
        try (var context = newRecoveryContext(recoveredQueries, null);
             var ignored = FlowBeanResolver.bind(context)) {
            restored.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restored.getPageTitle()).contains("system.roles.title");
            verify(recoveredQueries, atLeastOnce()).roles(any(PagedQuery.class));
        }
    }

    @Test
    void permissionsViewRoundTripsAndReResolvesServicesAfterDeserialization() throws Exception {
        var initialQueries = newNonSerializableQueries();
        var view = new PermissionsView(nonSerializableUserProvider(), nonSerializableAuth(), initialQueries);

        PermissionsView restored = roundTrip(view);

        var recoveredQueries = newNonSerializableQueries();
        try (var context = newRecoveryContext(recoveredQueries, null);
             var ignored = FlowBeanResolver.bind(context)) {
            restored.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restored.getPageTitle()).contains("system.permissions.title");
            verify(recoveredQueries, atLeastOnce()).permissions(any(PagedQuery.class));
        }
    }

    @Test
    void auditViewRoundTripsAndReResolvesServicesAfterDeserialization() throws Exception {
        var initialQueries = newNonSerializableQueries();
        var view = new AuditView(nonSerializableUserProvider(), nonSerializableAuth(), initialQueries);

        AuditView restored = roundTrip(view);

        var recoveredQueries = newNonSerializableQueries();
        try (var context = newRecoveryContext(recoveredQueries, null);
             var ignored = FlowBeanResolver.bind(context)) {
            restored.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restored.getPageTitle()).contains("system.audit.title");
            verify(recoveredQueries, atLeastOnce()).audit(any(PagedQuery.class));
        }
    }

    @Test
    void externalGrantsViewAndDefaultHomeViewRoundTripAndReResolveServices() throws Exception {
        var initialGrants = mock(ExternalGrantService.class);
        when(initialGrants.grants()).thenReturn(List.of(
                new ExternalGrantStore.ExternalGrant(SubjectId.of("ext-1"), "alice", "Alice", 0L, List.of("admin"))));
        var initialQueries = newNonSerializableQueries();

        var externalGrantsView = new ExternalGrantsView(
                nonSerializableUserProvider(), nonSerializableAuth(), initialGrants, initialQueries);
        ExternalGrantsView restoredGrants = roundTrip(externalGrantsView);

        var homeView = new DefaultHomeView(
                new AdminModuleRegistry(List.of()), nonSerializableUserProvider(), nonSerializableAuth());
        DefaultHomeView restoredHome = roundTrip(homeView);

        var recoveredQueries = newNonSerializableQueries();
        var recoveredGrants = mock(ExternalGrantService.class);
        try (var context = newRecoveryContext(recoveredQueries, recoveredGrants);
             var ignored = FlowBeanResolver.bind(context)) {
            restoredGrants.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restoredGrants.getPageTitle()).contains("system.external-grants.title");
            restoredHome.localeChange(new LocaleChangeEvent(ui, Locale.US));
            assertThat(restoredHome.getPageTitle()).contains("system.home.title");
        }
    }

    private CurrentUserProvider nonSerializableUserProvider() {
        var nonSerializableAnchor = new Object();
        return () -> {
            nonSerializableAnchor.hashCode();
            return Optional.of(actor);
        };
    }

    private static AuthorizationService nonSerializableAuth() {
        var auth = mock(AuthorizationService.class);
        when(auth.hasPermission(any(), any())).thenReturn(true);
        return auth;
    }

    private static AdministrationQueryService newNonSerializableQueries() {
        var queries = mock(AdministrationQueryService.class);
        when(queries.users(any(PagedQuery.class))).thenReturn(new PagedResult<>(
                List.of(new AdministrationQueryService.UserRow(UUID.randomUUID(), "alice", true, 1L)), 1));
        when(queries.roles(any(PagedQuery.class))).thenReturn(new PagedResult<>(
                List.of(new AdministrationQueryService.RoleRow(UUID.randomUUID(), "administrator", 1, List.of("system:user:read"))), 1));
        when(queries.permissions(any(PagedQuery.class))).thenReturn(new PagedResult<>(
                List.of(new AdministrationQueryService.PermissionRow("system:user:read", true)), 1));
        when(queries.audit(any(PagedQuery.class))).thenReturn(new PagedResult<>(
                List.of(new AdministrationQueryService.AuditRow(Instant.now(), "user:create", "user", "1", "SUCCESS", "cid-1")), 1));
        return queries;
    }

    private StaticApplicationContext newRecoveryContext(AdministrationQueryService queries,
                                                        ExternalGrantService externalGrants) {
        var context = new StaticApplicationContext();
        context.getBeanFactory().registerSingleton("currentUserProvider", nonSerializableUserProvider());
        context.getBeanFactory().registerSingleton("authorizationService", nonSerializableAuth());
        context.getBeanFactory().registerSingleton("queries", queries);
        context.getBeanFactory().registerSingleton("users", mock(UserAdministrationService.class));
        context.getBeanFactory().registerSingleton("roles", mock(RoleAdministrationService.class));
        context.getBeanFactory().registerSingleton("grants", mock(GrantPermissionUseCase.class));
        context.getBeanFactory().registerSingleton("catalog", new PermissionCatalog(Set.of()));
        context.getBeanFactory().registerSingleton("modules", new AdminModuleRegistry(List.of()));
        if (externalGrants != null) {
            context.getBeanFactory().registerSingleton("externalGrants", externalGrants);
        }
        context.refresh();
        return context;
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
}
