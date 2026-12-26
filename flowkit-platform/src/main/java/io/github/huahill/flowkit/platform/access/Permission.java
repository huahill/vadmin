package io.github.huahill.flowkit.platform.access;

import java.util.UUID;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;

public record Permission(UUID id, PermissionCode code) { }
