package io.github.huahill.flowkit.contracts.auth;

import java.util.Optional;

@FunctionalInterface
public interface ExternalIdentityMapper {
    Optional<CurrentUser> map(ExternalIdentity identity);
}
