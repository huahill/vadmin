package io.github.huahill.flowkit.contracts.auth;

import java.util.List;

/** Host-provided lookup of people in an external identity system. FlowKit does not speak that system's protocol. */
public interface ExternalDirectory {
    List<ExternalPerson> search(String query);
}
