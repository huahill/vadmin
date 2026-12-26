package io.github.huahill.flowkit.platform.access;

import io.github.huahill.flowkit.contracts.auth.PermissionCode;
import io.github.huahill.flowkit.contracts.auth.SubjectId;
import java.io.Serializable;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Role grants for external subjects. This is not a copy of the external user directory. */
public interface ExternalGrantStore {
    ExternalAccess access(SubjectId subject);

    Set<UUID> roleIds(SubjectId subject);

    boolean isLastAdministrator(SubjectId subject);

    boolean includesAdministrator(Set<UUID> roleIds);

    boolean hasAdministrator();

    void replaceRoles(SubjectId subject, String label, Set<UUID> roleIds);

    void remove(SubjectId subject);

    void ensureAdministrator(SubjectId subject);

    void ensureAdministrator(SubjectId subject, String label);

    List<ExternalGrant> list();

    record ExternalAccess(Set<PermissionCode> permissions, long authVersion) implements Serializable {
        public ExternalAccess {
            permissions = Set.copyOf(permissions);
        }
    }

    record ExternalGrant(SubjectId subject, String label, String displayName, long authVersion, List<String> roleCodes)
            implements Serializable {
        public ExternalGrant {
            roleCodes = List.copyOf(roleCodes);
            displayName = displayName == null ? "" : displayName;
        }
    }
}
