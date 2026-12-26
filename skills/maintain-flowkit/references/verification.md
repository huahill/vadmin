# Verification

Run the repository Maven wrapper from the repository root. The Java baseline is the root POM's `java.version`; do not copy its current patch level into this skill. Do not use a system `mvn` when the wrapper is available.

Start with the narrowest useful test:

```bash
./mvnw -pl <module> test
./mvnw -pl <module> -am test
```

| Change | Command |
| --- | --- |
| Contract | `./mvnw -pl flowkit-core/flowkit-contracts test` |
| IAM use case | `./mvnw -pl flowkit-core/flowkit-iam -am test` |
| Flow pattern, route guard, web/bean primitive, or anchor | `./mvnw -pl flowkit-core/flowkit-flow -am test` |
| Redis failover integration core | `./mvnw -pl flowkit-integrations/flowkit-failover-redis -am test` |
| Spring runtime or failover adapter | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-runtime,flowkit-runtime/flowkit-spring/flowkit-spring-failover-redis -am test` |
| Security or OIDC adapter | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-security -am test` |
| JPA adapter | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-jpa -am test` |
| JDBC adapter | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-jdbc -am test` |
| Boot error handling or correlation | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-boot -am test` |
| Module assembly or translations | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-spring-flow -am test` |
| Default shell or system administration | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-admin -am test` |
| Starter contents | `./mvnw -pl flowkit-runtime/flowkit-spring/flowkit-admin-spring-boot-starter -am test` |
| Reference app, BOM contract, or architecture rules | `./mvnw -pl flowkit-reference-app -am test` |
| Browser or OIDC integration | `./mvnw -pl flowkit-reference-app -am verify` |
| Release workflow contract | `bash scripts/verify-release-workflows-test.sh` |
| Vaadin update policy | `python3 -B scripts/test-update-vaadin.py` (Python 3.11+) and `./mvnw -pl flowkit-reference-app -am test` |
| Spring Boot consumer compatibility | Stage once with `bash scripts/verify-boot-consumer.sh "$repo" build` in a fresh temporary repository, then run `bash scripts/verify-boot-consumer.sh "$repo" "$boot"` for each `boot-consumer` matrix entry. See `docs/contributing.md`. |

`BrowserE2EIT` and `KeycloakOidcIT` are Failsafe integration tests. `test` does not run them; `verify` does.

For a public API, starter dependency, BOM entry, auto-configuration, route registration, or production frontend change, run both:

```bash
./mvnw -B -ntp verify
./mvnw -B -ntp -Pproduction verify
```

`.github/workflows/verify.yml` runs wrapper `verify`, production `verify` and the container build. Its consumer jobs share one set of FlowKit artifacts across all Boot versions. Keep both getting-started guides aligned with the matrix. A green module test does not replace that gate for a release-sensitive change.

A change to permissions, database migrations, security adapters, or Flow interaction needs a unit, integration, or browser test beside the affected behavior. Run `git diff --check` before committing.

A documentation-only edit to a getting-started, deployment, release, or contribution guide still needs `ConsumerBomContractTest`, because that test locks the BOM and Flow plugin wording in both languages.
