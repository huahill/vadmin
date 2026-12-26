package io.github.huahill.flowkit.springjdbc;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.platform.access.AccessControlRepository;
import io.github.huahill.flowkit.platform.access.Permission;
import io.github.huahill.flowkit.platform.access.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC permission-grant adapter for a host-managed IAM schema. */
public final class JdbcAccessControlRepository implements AccessControlRepository {
    private final JdbcTemplate jdbc;
    private final JdbcIamTables tables;
    private final UuidStorage uuids;

    private final boolean externalIdentity;

    public JdbcAccessControlRepository(JdbcTemplate jdbc, String tablePrefix, UuidStorage uuids) {
        this(jdbc, tablePrefix, uuids, false);
    }

    public JdbcAccessControlRepository(JdbcTemplate jdbc, String tablePrefix, UuidStorage uuids,
                                       boolean externalIdentity) {
        this.jdbc = java.util.Objects.requireNonNull(jdbc);
        this.tables = new JdbcIamTables(tablePrefix);
        this.uuids = java.util.Objects.requireNonNull(uuids);
        this.externalIdentity = externalIdentity;
    }

    @Override
    public Optional<Role> findRoleByCode(String code) {
        return jdbc.query("SELECT id, code FROM " + tables.roles() + " WHERE code = ?",
                (rs, row) -> new Role(UUID.fromString(rs.getString("id")), rs.getString("code")), code)
                .stream().findFirst();
    }

    @Override
    public Optional<Permission> findPermissionByCode(PermissionCode code) {
        return jdbc.query("SELECT id, code FROM " + tables.permissions() + " WHERE code = ?",
                (rs, row) -> new Permission(UUID.fromString(rs.getString("id")), PermissionCode.of(rs.getString("code"))),
                code.value()).stream().findFirst();
    }

    @Override
    public void grantPermission(UUID roleId, UUID permissionId) {
        jdbc.queryForList("SELECT id FROM " + tables.roles() + " WHERE id = ? FOR UPDATE", uuids.parameter(roleId));
        jdbc.update("INSERT INTO " + tables.rolePermissions() + " (role_id, permission_id) SELECT ?, ? "
                        + "WHERE NOT EXISTS (SELECT 1 FROM " + tables.rolePermissions()
                        + " WHERE role_id = ? AND permission_id = ?)",
                uuids.parameter(roleId), uuids.parameter(permissionId), uuids.parameter(roleId), uuids.parameter(permissionId));
    }

    @Override
    public boolean hasGrantedPermission(UUID roleId, UUID permissionId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + tables.rolePermissions()
                + " WHERE role_id = ? AND permission_id = ?", Long.class,
                uuids.parameter(roleId), uuids.parameter(permissionId));
        return count != null && count > 0L;
    }

    @Override
    public int grantedPermissionCount(UUID roleId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + tables.rolePermissions() + " WHERE role_id = ?",
                Long.class, uuids.parameter(roleId));
        return count == null ? 0 : count.intValue();
    }

    @Override
    public boolean revokePermission(UUID roleId, UUID permissionId) {
        return jdbc.update("DELETE FROM " + tables.rolePermissions() + " WHERE role_id = ? AND permission_id = ?",
                uuids.parameter(roleId), uuids.parameter(permissionId)) > 0;
    }

    @Override
    public void incrementAuthVersionForRole(UUID roleId) {
        if (externalIdentity) {
            jdbc.update("UPDATE " + tables.externalSubjects() + " SET auth_version = auth_version + 1 "
                    + "WHERE subject IN (SELECT subject FROM " + tables.externalGrants() + " WHERE role_id = ?)",
                    uuids.parameter(roleId));
            return;
        }
        jdbc.update("UPDATE " + tables.users() + " SET auth_version = auth_version + 1 WHERE id IN (SELECT user_id FROM "
                + tables.userRoles() + " WHERE role_id = ?)", uuids.parameter(roleId));
    }
}
