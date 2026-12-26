package io.huahill.flowkit.springjdbc;

import io.huahill.flowkit.contracts.auth.CurrentUser;
import io.huahill.flowkit.contracts.auth.ExternalAccessResolver;
import io.huahill.flowkit.contracts.auth.ExternalIdentity;
import io.huahill.flowkit.contracts.auth.SubjectId;
import io.huahill.flowkit.iam.access.ExternalGrantStore;

/** Resolves an external login from FlowKit role grants. It does not create a local account. */
public final class JdbcExternalAccessResolver implements ExternalAccessResolver {
    private final ExternalGrantStore grants;

    public JdbcExternalAccessResolver(ExternalGrantStore grants) {
        this.grants = grants;
    }

    @Override
    public CurrentUser resolve(ExternalIdentity identity) {
        SubjectId subject = SubjectId.of(identity.subject());
        var access = grants.access(subject);
        String username = identity.displayName() == null || identity.displayName().isBlank()
                ? subject.value() : identity.displayName().strip();
        return new CurrentUser(subject, username, access.permissions(), access.authVersion());
    }
}
