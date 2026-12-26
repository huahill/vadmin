package io.github.huahill.flowkit.platform.access;

import java.util.Optional;
import java.util.UUID;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;

public interface AccessControlRepository {
    Optional<Role> findRoleByCode(String code);
    Optional<Permission> findPermissionByCode(PermissionCode code);
    void grantPermission(UUID roleId, UUID permissionId);
    boolean hasGrantedPermission(UUID roleId, UUID permissionId);
    int grantedPermissionCount(UUID roleId);
    /** @return whether a grant row was removed */
    boolean revokePermission(UUID roleId, UUID permissionId);
    void incrementAuthVersionForRole(UUID roleId);
}
