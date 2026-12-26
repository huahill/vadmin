package io.github.huahill.flowkit.springsecurity.auth;

import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUser;
import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.contracts.error.BusinessFailure;
import io.github.huahill.flowkit.contracts.error.ErrorCode;
import java.util.Map;

public final class SpringAuthorizationService implements AuthorizationService {
    @Override
    public boolean hasPermission(CurrentUser user, PermissionCode permission) {
        return user.permissions().contains(permission);
    }

    @Override
    public void requirePermission(CurrentUser user, PermissionCode permission) {
        if (!hasPermission(user, permission)) {
            throw new BusinessFailure(ErrorCode.AUTHORIZATION_DENIED, "authorization.denied", Map.of());
        }
    }
}
