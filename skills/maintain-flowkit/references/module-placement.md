# Module Placement

Read this before adding or moving a class, module, adapter, or document. If it disagrees with `docs/en/dev/architecture.md` or an architecture test, those win; update this file in the same change.

## Ownership

| Change | Location |
| --- | --- |
| Identity, authorization, audit, error, file, or navigation contract | `flowkit-contracts`, under `io.github.huahill.flowkit.contracts` |
| Framework-free RBAC use cases and ports | `flowkit-platform`, under `io.github.huahill.flowkit.platform` |
| Spring-free Flow patterns, route guards, module metadata, or the consumer anchor type | `flowkit-flow`, under `io.github.huahill.flowkit.flow` |
| Repeated administration page workflow | `flowkit-flow` package `io.github.huahill.flowkit.flow.patterns` |
| Local authentication or the optional OIDC adapter | `flowkit-spring/flowkit-spring-security` |
| JPA and Flyway RBAC or audit storage | `flowkit-spring/flowkit-spring-jpa` |
| Opt-in JDBC IAM for a host-migrated MySQL or PostgreSQL schema | `flowkit-spring/flowkit-spring-jdbc` |
| Correlation ID and Problem Details configuration | `flowkit-spring/flowkit-spring-boot` |
| Module assembly, dynamic routes, composite translations, or locale preference | `flowkit-spring/flowkit-spring-flow` |
| Shared lightweight runtime (gateway public path prefix, AOT `@Route` prototype support, deserialization bean resolver) | `flowkit-spring/flowkit-spring-runtime`, under `io.github.huahill.flowkit.runtime` |
| Opt-in fenced Redis session failover (Lua leases, cross-version envelope, `SessionScopeMatcher`) | `flowkit-spring/flowkit-spring-failover-redis`, under `io.github.huahill.flowkit.failover.redis` |
| Shared runtime starter (zero Admin, Security, JPA, Redis) | `flowkit-spring/flowkit-runtime-spring-boot-starter` |
| Opt-in failover starter (zero Admin, Security, JPA) | `flowkit-spring/flowkit-failover-redis-spring-boot-starter` |
| Default shell, serializable system administration, default `AdminModule`, shell brand rendering, or product translations | `flowkit-spring/flowkit-admin` |
| Product name property `flowkit.brand.name`, shared by login and the shell | `flowkit-spring/flowkit-spring-security` |
| Consumer dependency aggregation | `flowkit-spring/flowkit-admin-spring-boot-starter` |
| Consumer version alignment for FlowKit modules and the Vaadin line | `flowkit-bom` |
| Proof that an ordinary application can adopt the starter | `flowkit-reference-app` |

## Dependency Direction

- `flowkit-contracts`, `flowkit-platform`, and `flowkit-flow` do not depend on Spring, Jakarta Persistence, or Flyway. `flowkit-reference-app` `ArchitectureTest` enforces this.
- `flowkit.brand.name` is bound in `flowkit-spring-security` so the login route and the default shell share one product name. The shell module renders it and does not redefine the property.
- Classes in `io.github.huahill.flowkit.administration` consume the platform storage contract. They do not depend on `springjpa`, `springjdbc`, Spring JDBC, or Jakarta Persistence. `AdministrationArchitectureTest` enforces this.
- Only the default administration packages, `flowkit-spring-flow`, and the reference app depend on `flowkit-spring-flow`.
- The reference app does not acquire classes whose names claim ownership of the default shell, theme, appearance, system administration, or module configuration.
- Put `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` in the capability module that owns the behavior. Current owners are `flowkit-spring-runtime`, `flowkit-spring-failover-redis`, `flowkit-admin`, `flowkit-spring-jpa`, `flowkit-spring-jdbc`, and `flowkit-spring-flow`. Spring Security and Boot error configuration use explicit `@Configuration` in their own modules. Starters own neither imports nor Java.

## Routes And Anchors

- A product entry point that Flow must visit directly may use `@Route` or `@Layout`. The current cases are login, home, access denied, system error, and `DefaultMainLayout`.
- Built-in dynamic system views do not declare their own `@Route`. `DefaultMainLayout` carries one `@Uses` for each of them.
- `AdminModuleViewAnchor` is the entry point for a consumer's dynamic business views. Keep `serviceInit` empty and final. Do not register an anchor subclass as a Spring bean or through `META-INF/services`.
- Do not put `@Route` on a consumer view, and do not put that consumer's `@Uses` on a Spring Boot application class.
