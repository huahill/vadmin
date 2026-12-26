package io.huahill.flowkit.iam.access;

import io.huahill.flowkit.contracts.auth.PermissionCode;

public record GrantPermissionCommand(String roleCode, PermissionCode permissionCode) { }
