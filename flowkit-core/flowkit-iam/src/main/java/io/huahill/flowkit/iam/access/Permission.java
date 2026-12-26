package io.huahill.flowkit.iam.access;

import java.util.UUID;

import io.huahill.flowkit.contracts.auth.PermissionCode;

public record Permission(UUID id, PermissionCode code) { }
