# Starter, BOM, And Anchors

## Starters

FlowKit exposes three Spring Boot starters, all pure dependency aggregates with no main Java or `AutoConfiguration.imports`:

- `flowkit-runtime-spring-boot-starter` aggregates `flowkit-spring-runtime`, `spring-boot-starter-webmvc`, `vaadin-core`, `vaadin-spring`, and optional `vaadin-dev`. It contains zero Admin shell, Spring Security, JPA/DB, or Redis dependencies. Guarded by `RuntimeStarterDependencyTest`.
- `flowkit-failover-redis-spring-boot-starter` aggregates `flowkit-spring-failover-redis`, `flowkit-runtime-spring-boot-starter`, and `spring-boot-starter-data-redis`. It contains zero Admin shell, Spring Security, or JPA/DB dependencies. Guarded by `FailoverRedisStarterDependencyTest`.
- `flowkit-admin-spring-boot-starter` aggregates `flowkit-runtime-spring-boot-starter`, `flowkit-admin`, `flowkit-spring-security`, `flowkit-spring-jpa`, `flowkit-spring-boot`, and `flowkit-spring-flow`, plus `spring-boot-starter`, optional `vaadin-dev`, and runtime-scoped PostgreSQL. It never pulls Redis or `flowkit-spring-jdbc`. Guarded by `StarterDependencyTest`.

Do not add main Java, auto-configuration, the reference app, an example module, or `flowkit-spring-jdbc`. JDBC remains an explicit consumer dependency, enabled with `flowkit.jdbc.enabled=true`. A consumer that chooses JDBC excludes the starter's `flowkit-spring-jpa`; do not make that exclusion the default. `StarterDependencyTest` guards the composition.

## BOM

`flowkit-bom` is the consumer-imported bill of materials. It aligns the published FlowKit modules and imports `vaadin-bom`. It does not manage Spring Boot.

Its managed dependency list must match `dependencyManagement` in the root `pom.xml`. `ConsumerBomContractTest` rejects drift, rejects managing `flowkit-bom` or `flowkit-reference-app`, and rejects exporting internal lines such as `spring-boot-dependencies`, the Testcontainers BOM, and Flyway. Do not add an internal-only line to the parent section merely because the BOM imports the parent.

Adoption guides import `flowkit-bom`. They do not tell a consumer to import `vaadin-bom` or pin `${vaadin.version}`. The `flow-maven-plugin` version is the root POM's `flow-maven-plugin.version` property. It must equal the `com.vaadin:flow-server` version managed by `vaadin-bom`, not `vaadin.version`. Deployment guides tell consumers to resolve that Flow version; they do not copy the current patch number. `ConsumerBomContractTest` checks both.

`.github/workflows/update-vaadin.yml` owns both updates. Dependabot ignores both coordinates. The updater reads the managed Flow server from the candidate BOM's effective POM, checks plugin availability, and proposes one PR per stable Vaadin release on the current major line. Leave the shaded `flow-build-tools` test dependency under BOM management.

## Production Frontend

Flow's production scanner does not visit a Spring Boot application class, and it does not visit a view registered only through `AdminModule`.

- For a built-in dynamic system view, add `@Uses` to `DefaultMainLayout`.
- For a consumer dynamic view, the consumer subclasses `AdminModuleViewAnchor` and adds one `@Uses` on that subclass. FlowKit does not declare `@Uses` for consumer views.
- Plain `test` does not prove production frontend discovery. Use the production command in `references/verification.md`.

## Shell Replacement

The default shell is all-or-nothing. A consumer that needs a different shell supplies `AdminHostLayout`, its own `AppShellConfigurator`, and its stylesheet configuration. It still uses module assembly, permissions, route guards, and the composite translation provider. Do not add product configuration that replaces only a header, navigation item, page, or visual fragment.
