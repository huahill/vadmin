package io.huahill.flowkit.iam.access;

import io.huahill.flowkit.contracts.auth.CurrentUser;

public interface GrantPermissionUseCase {
    void grant(CurrentUser actor, GrantPermissionCommand command);

    void revoke(CurrentUser actor, GrantPermissionCommand command);
}
