package io.github.huahill.flowkit.springjpa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AccessControlTablesTest {
    @Test
    void usesVadminWhenTheConfiguredPrefixIsMissing() {
        var tables = AccessControlTables.of(null);

        assertThat(tables.prefix()).isEqualTo("flowkit_");
        assertThat(tables.users()).isEqualTo("flowkit_users");
        assertThat(tables.roles()).isEqualTo("flowkit_roles");
        assertThat(tables.permissions()).isEqualTo("flowkit_permissions");
        assertThat(tables.userRoles()).isEqualTo("flowkit_user_roles");
        assertThat(tables.rolePermissions()).isEqualTo("flowkit_role_permissions");
        assertThat(tables.auditEntries()).isEqualTo("flowkit_audit_entries");
    }

    @Test
    void lowercasesAndAppendsOneTrailingUnderscore() {
        assertThat(AccessControlTables.of("flowkit").prefix()).isEqualTo("flowkit_");
        assertThat(AccessControlTables.of("flowkit_").prefix()).isEqualTo("flowkit_");
        assertThat(AccessControlTables.of("CI").users()).isEqualTo("ci_users");
    }

    @Test
    void rejectsBlankOrNonIdentifierPrefixes() {
        assertThatThrownBy(() -> AccessControlTables.of(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccessControlTables.of(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccessControlTables.of(" ci"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccessControlTables.of("1ci"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccessControlTables.of("ci-app"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAPrefixThatCannotFitInAPostgreSqlIdentifier() {
        var accepted = "a".repeat(46);
        var rejected = "a".repeat(47);

        assertThat(AccessControlTables.of(accepted).rolePermissions()).hasSize(63);
        assertThatThrownBy(() -> AccessControlTables.of(rejected))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
