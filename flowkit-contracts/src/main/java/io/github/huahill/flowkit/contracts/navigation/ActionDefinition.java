package io.github.huahill.flowkit.contracts.navigation;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;

public record ActionDefinition(String actionId, PermissionCode requiredPermission, boolean destructive) { }
