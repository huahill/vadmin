package io.github.huahill.flowkit.contracts.auth;

/** Turns an authenticated external identity into the current user, including roles granted in FlowKit. */
public interface ExternalAccessResolver {
    CurrentUser resolve(ExternalIdentity identity);
}
