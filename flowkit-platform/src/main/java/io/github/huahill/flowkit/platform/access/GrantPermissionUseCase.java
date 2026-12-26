package io.github.huahill.flowkit.platform.access;

import io.github.huahill.flowkit.contracts.auth.CurrentUser;

public interface GrantPermissionUseCase {
    void grant(CurrentUser actor, GrantPermissionCommand command);

    void revoke(CurrentUser actor, GrantPermissionCommand command);
}
