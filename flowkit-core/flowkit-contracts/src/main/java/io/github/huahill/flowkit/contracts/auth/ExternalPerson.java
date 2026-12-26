package io.github.huahill.flowkit.contracts.auth;

import java.io.Serializable;

/** A person from an external directory. The subject is the only identity FlowKit stores. */
public record ExternalPerson(SubjectId subject, String username, String displayName) implements Serializable {
    public ExternalPerson {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        username = username.strip();
        displayName = displayName == null || displayName.isBlank() ? username : displayName.strip();
    }

    /** Readable account shown to administrators: the name, and the login when they differ. */
    public String accountLabel() {
        if (displayName.equals(username)) {
            return username;
        }
        return displayName + " (" + username + ")";
    }
}
