package io.github.huahill.flowkit.views;

import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.flow.navigation.PermissionProtectedView;
import io.github.huahill.flowkit.runtime.spring.FlowBeanResolver;

/**
 * Shared base class for built-in FlowKit administration views that re-resolves {@code transient}
 * identity and authorization collaborators from Spring after session failover deserialization.
 */
abstract class SystemAdministrationView extends PermissionProtectedView {

    protected SystemAdministrationView(CurrentUserProvider currentUserProvider, AuthorizationService authorization) {
        super(currentUserProvider, authorization);
    }

    @Override
    protected final CurrentUserProvider resolveCurrentUserProvider() {
        return FlowBeanResolver.resolve(CurrentUserProvider.class);
    }

    @Override
    protected final AuthorizationService resolveAuthorizationService() {
        return FlowBeanResolver.resolve(AuthorizationService.class);
    }
}
