package io.huahill.flowkit.contracts.navigation;

import io.huahill.flowkit.contracts.auth.PermissionCode;

public record ActionDefinition(String actionId, PermissionCode requiredPermission, boolean destructive) { }
