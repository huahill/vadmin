package io.github.huahill.flowkit.flow.navigation;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUser;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import jakarta.annotation.security.PermitAll;
import java.util.Objects;

/**
 * Authorization-only base class for administration pages that require a single permission to enter.
 *
 * <p>Holds {@link CurrentUserProvider} and {@link AuthorizationService} as {@code transient}
 * collaborators so subclasses can serialize cleanly into external session stores and re-resolve
 * services after failover by overriding {@link #resolveCurrentUserProvider()} and
 * {@link #resolveAuthorizationService()}.</p>
 */
@PermitAll
public abstract class PermissionProtectedView extends VerticalLayout implements BeforeEnterObserver {
    private transient CurrentUserProvider currentUserProvider;
    private transient AuthorizationService authorization;

    protected PermissionProtectedView(CurrentUserProvider currentUserProvider, AuthorizationService authorization) {
        this.currentUserProvider = Objects.requireNonNull(currentUserProvider, "currentUserProvider");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
        setSizeFull();
        setPadding(false);
    }

    protected abstract PermissionCode requiredPermission();

    protected final CurrentUserProvider currentUserProvider() {
        if (currentUserProvider == null) {
            currentUserProvider = Objects.requireNonNull(resolveCurrentUserProvider(), "currentUserProvider");
        }
        return currentUserProvider;
    }

    protected final AuthorizationService authorization() {
        if (authorization == null) {
            authorization = Objects.requireNonNull(resolveAuthorizationService(), "authorization");
        }
        return authorization;
    }

    protected CurrentUserProvider resolveCurrentUserProvider() {
        throw new IllegalStateException("CurrentUserProvider is unavailable after deserialization");
    }

    protected AuthorizationService resolveAuthorizationService() {
        throw new IllegalStateException("AuthorizationService is unavailable after deserialization");
    }

    protected final CurrentUser requireCurrentUser() {
        return currentUserProvider().currentUser().orElseThrow();
    }

    @Override
    public final void beforeEnter(BeforeEnterEvent event) {
        var user = currentUserProvider().currentUser();
        if (user.isEmpty()) {
            event.rerouteTo("login");
        } else if (!authorization().hasPermission(user.get(), requiredPermission())) {
            event.rerouteTo("access-denied");
        }
    }
}
