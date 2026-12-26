package io.github.huahill.flowkit.contracts.navigation;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;

public record NavigationEntry(String pageId, String titleKey, String iconKey, int order, PermissionCode requiredPermission) { }
