package io.github.huahill.flowkit.app.auth;

import io.github.huahill.flowkit.contracts.auth.CurrentUser;
import io.github.huahill.flowkit.contracts.auth.ExternalIdentity;
import io.github.huahill.flowkit.contracts.auth.ExternalIdentityMapper;
import io.github.huahill.flowkit.contracts.auth.LocalUserAccount;
import io.github.huahill.flowkit.contracts.auth.LocalUserAccountLookup;
import java.util.List;
import java.util.Optional;

public final class ConfiguredExternalIdentityMapper implements ExternalIdentityMapper {
    private final List<OidcIdentityLinkProperties.Link> links;
    private final LocalUserAccountLookup accountLookup;

    public ConfiguredExternalIdentityMapper(List<OidcIdentityLinkProperties.Link> links,
                                            LocalUserAccountLookup accountLookup) {
        this.links = List.copyOf(links);
        this.accountLookup = accountLookup;
    }

    @Override
    public Optional<CurrentUser> map(ExternalIdentity identity) {
        var matches = links.stream().filter(link -> matches(link, identity)).toList();
        if (matches.size() != 1) {
            return Optional.empty();
        }
        return accountLookup.findByUsername(matches.getFirst().username())
                .filter(LocalUserAccount::enabled)
                .map(account -> new CurrentUser(account.userId(), account.username(), account.permissions(),
                        account.authVersion()));
    }

    private boolean matches(OidcIdentityLinkProperties.Link link, ExternalIdentity identity) {
        return link != null
                && link.issuer() != null
                && link.issuer().isAbsolute()
                && link.subject() != null
                && !link.subject().isBlank()
                && link.username() != null
                && !link.username().isBlank()
                && link.issuer().equals(identity.issuer())
                && link.subject().equals(identity.subject());
    }
}
