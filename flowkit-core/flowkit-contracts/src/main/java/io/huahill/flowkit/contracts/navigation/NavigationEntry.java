package io.huahill.flowkit.contracts.navigation;

import io.huahill.flowkit.contracts.auth.PermissionCode;

public record NavigationEntry(String pageId, String titleKey, String iconKey, int order, PermissionCode requiredPermission) { }
