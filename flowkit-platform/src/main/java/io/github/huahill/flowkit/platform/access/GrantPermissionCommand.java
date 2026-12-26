package io.github.huahill.flowkit.platform.access;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;

public record GrantPermissionCommand(String roleCode, PermissionCode permissionCode) { }
