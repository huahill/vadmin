package io.github.huahill.flowkit.springjpa.access;

import io.github.huahill.flowkit.springjpa.IdentityUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "flowkit_roles")
public class JpaRoleEntity {
    @Id
    @IdentityUuid
    @Column(length = 36)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String code;

    protected JpaRoleEntity() { }

    public JpaRoleEntity(UUID id, String code) {
        this.id = id;
        this.code = code;
    }

    public UUID id() {
        return id;
    }

    public String code() {
        return code;
    }
}
