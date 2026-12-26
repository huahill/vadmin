# FlowKit

English | [简体中文](README.zh-CN.md)

**Production-ready Spring Boot + Vaadin Flow suite: shared runtime, optional Redis fenced failover, and a batteries-included admin starter.**

FlowKit provides modular Spring Boot starters for building both **business frontends**
and **administration consoles** in Java with [Vaadin Flow](https://vaadin.com/docs/latest/flow).
Every capability is layered so standalone frontends, single-replica admin consoles,
and coexisting multi-replica deployments import only the modules they need.

## Why FlowKit?

Shipping Vaadin Flow applications in production—whether an internal administration
console or a user-facing business UI embedded in an existing portal—consistently
hits the same infrastructure gaps:

- **Shared production runtime**: reverse-proxy public path prefix rewriting (for
  example `/rdc-ci/admin/*` forwarded as `/admin/*`), Spring Boot AOT support for
  standalone `@Route` views with constructor injection, and `transient` Spring
  bean re-resolution after failover.
- **Multi-replica high availability**: sticky-session-free Kubernetes deployments
  need Lua-fenced Redis session takeover, slow-request lease renewal, cross-version
  safe degradation, static-asset lock bypass, and cookie/namespace isolation.
- **Batteries-included administration**: internal consoles need authentication,
  RBAC, Users/Roles/Permissions/Audit pages, responsive Aura navigation, and
  reusable data workspace patterns without rebuilding them in every service.

FlowKit packages these three layers behind one BOM (`flowkit-bom`) and cleanly
separated starters.

## Starters and Dependency Combinations

Import `flowkit-bom` and pick only the starters your application needs:

| Application shape | Dependencies (aligned via `flowkit-bom`) | Dependency boundary |
| --- | --- | --- |
| **Standalone Flow frontend (single replica)** | `flowkit-runtime-spring-boot-starter` | **Zero** Admin shell, Spring Security, JPA/Flyway, or Redis |
| **Standalone Flow frontend (multi-replica)** | `flowkit-runtime-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | **Zero** Admin shell, Spring Security, JPA/Flyway, or IAM tables |
| **Admin console (single replica)** | `flowkit-admin-spring-boot-starter` | Includes lightweight runtime (gateway prefix & AOT), **zero Redis** |
| **Coexisting Admin + Frontend (multi-replica)** | `flowkit-admin-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | Serializable built-in system views + scope-isolated Redis failover cookies |

## What You Get

| Layer | Capabilities |
| --- | --- |
| **Shared Flow Runtime** | Reverse-proxy public path prefix rewriting (`flowkit.web.public-path-prefix.*`), `@FlowRoutePrototype` + AOT reflection hints for standalone `@Route` views, and `FlowBeanResolver` for deserialization. |
| **Opt-in Redis Failover** | Lua-fenced `FencedRedisSessionRepository`, background lease renewal, cross-version envelope degradation, static asset lock bypass, and pluggable `SessionScopeMatcher` (`all` / `frontend-only` / `admin-only` / `coexist`) with dedicated cookies isolated from `JSESSIONID`. |
| **Admin Console Suite** | Local login and optional OIDC/external identity, RBAC, serializable Users/Roles/Permissions/Audit/External Grants pages, responsive Vaadin Aura shell (system/light/dark), `AdminModule` assembly, and shared `DataWorkspace` patterns. |
| **Operational Diagnostics** | Request correlation IDs and RFC 9457 Problem Details (`urn:flowkit:error:*`) for HTTP errors. |

## Architecture

FlowKit separates the shared Flow runtime, optional fenced Redis failover,
administration product, and framework-free core contracts. Both business
frontends and administration consoles share the same runtime and failover layers.

![FlowKit layered module architecture](docs/diagrams/flowkit-architecture.svg)

| Area | Modules and responsibilities |
| --- | --- |
| Consumer BOM | `flowkit-bom` aligns published FlowKit modules and the Vaadin line (never manages Spring Boot). |
| Shared runtime | `flowkit-flow` (runtime-neutral web/bean primitives) + `flowkit-spring-runtime` + `flowkit-runtime-spring-boot-starter`: reverse-proxy public path prefix rewriting, Spring Boot AOT standalone `@Route` prototype bean support, and deserialization bean resolution. Zero Admin, Security, JPA, or Redis dependencies. |
| Opt-in HA failover | `flowkit-integrations/flowkit-failover-redis` (framework-free core & `RedisSessionStoreClient` SPI) + `flowkit-spring-failover-redis` + `flowkit-failover-redis-spring-boot-starter`: Lua-fenced Redis session takeover, slow-request lease renewal, auto/cross-version envelope degradation, static asset lock bypass, and `SessionScopeMatcher` with cookie/namespace isolation. Zero Admin, Security, or JPA dependencies. |
| Administration starter | `flowkit-admin-spring-boot-starter` aggregates `flowkit-runtime-spring-boot-starter`, `flowkit-admin`, security, JPA, Boot, and Flow adapters (zero Redis, zero JDBC). |
| Administration product | `flowkit-admin` owns the default shell, global utilities, and serializable system administration pages (Users, Roles, Permissions, Audit, External Grants). |
| Spring Boot integration | `flowkit-spring-flow` assembles modules; `flowkit-spring-security` integrates authentication; `flowkit-spring-boot` handles request correlation and HTTP errors. |
| Persistence | `flowkit-spring-jpa` provides default IAM and audit storage; `flowkit-spring-jdbc` is an opt-in IAM adapter for host-managed schemas. |
| Reusable core | `flowkit-contracts` defines contracts; `flowkit-iam` implements RBAC use cases and ports; `flowkit-flow` provides Vaadin Flow patterns, navigation metadata, view guards, `PublicPathPrefixFilter`, and `FlowBeanResolver`. |

The contracts, IAM, Flow, and Redis failover core modules do not depend on Spring,
Lettuce, or Jakarta Persistence. Architecture tests enforce these boundaries. Read the
[Architecture Guide](docs/en/architecture.md) for dependency direction and
extension points.

## Quick Adoption Paths

### 1. Business Frontend (Standalone or Multi-Replica)

Depend on `flowkit-runtime-spring-boot-starter` (plus
`flowkit-failover-redis-spring-boot-starter` when running multiple replicas):

```java
@FlowRoutePrototype
@Route(value = "projects/:projectId/environments", autoLayout = false)
public final class ProjectEnvironmentsView extends Div {
    private transient EnvironmentService service;

    public ProjectEnvironmentsView(EnvironmentService service) {
        this.service = service;
    }

    private EnvironmentService service() {
        if (service == null) {
            service = FlowBeanResolver.resolve(EnvironmentService.class);
        }
        return service;
    }
}
```

See [Shared Flow Runtime](docs/en/runtime.md) and
[Session Failover](docs/en/session-failover.md) for reverse-proxy prefixing,
AOT support, and `SessionScopeMatcher` configuration.

### 2. Administration Console (`AdminModule`)

Import `flowkit-bom` and add `flowkit-admin-spring-boot-starter`. Contribute
business administration pages through `AdminModule` beans:

![How an AdminModule is declared, validated, and assembled](docs/diagrams/flowkit-module-flow.svg)

```java
@Bean
AdminModule inventoryModule() {
    var read = PermissionCode.of("inventory:item:read");
    return AdminModule.of("inventory",
        List.of(new AdminNavigationGroup("inventory", "inventory.navigation", 200)),
        List.of(new AdminPage("inventory.items", "inventory", "inventory.items.title",
            "inventory.items.intent", "cube", 100, "inventory/items", read,
            InventoryView.class)),
        Set.of(read),
        List.of(new AdminMessageBundle("inventory", "i18n.inventory")));
}
```

Register `InventoryView` as a prototype-scoped Spring bean without `@Route`,
and declare a production frontend anchor:

```java
@Uses(InventoryView.class)
public final class InventoryFrontendAnchor extends AdminModuleViewAnchor {
}
```

See [Getting Started](docs/en/getting-started.md) and
[Modules](docs/en/modules.md) for the complete setup, translations, and
production anchor rules.

## Access Control

Business modules declare permission codes such as `inventory:item:read` and
`inventory:item:update`. FlowKit filters navigation and checks access to
registered page routes; `PermissionProtectedView` guards view entry. Business
services and commands must still enforce authorization before reading protected
data or changing state.

See [Security](docs/en/security.md) for local authentication, optional OIDC or
external identity integration, and deployment considerations.

## AI & Agent Integration

If your team builds or maintains FlowKit applications with AI coding agents
(such as Claude Code, Codex, Cursor, or Antigravity), we recommend installing
[`domain-architecture-skills`](https://github.com/huahill/domain-architecture-skills)
and using its **`using-flowkit`** skill.

`domain-architecture-skills` is an optional design- and coding-time skill plugin
installed separately from FlowKit—it is **not** a runtime or Maven dependency.
When activated on a downstream Java project, `using-flowkit` guides the agent
through:

- **Minimal starter selection**: picking only the required application shape
  (`runtime` only, `admin`, `runtime + failover-redis`, or `coexist`) without
  pulling unnecessary Admin, Security, JPA, or Redis dependencies.
- **Spring Boot & AOT wiring**: configuring `flowkit.*` properties, reverse-proxy
  `public-path-prefix` rewriting, `@FlowRoutePrototype` for constructor-injected
  standalone `@Route` views under Spring Boot AOT, and `AdminModuleViewAnchor`
  `@Uses` production frontend anchors.
- **Module & view conventions**: declaring `AdminModule` metadata, permissions,
  bilingual translation bundles, and `DataWorkspace` page interactions.
- **Production guardrails**: enforcing Vaadin Aura zero-Lumo styling,
  session-failover serialization (`transient` collaborators + `FlowBeanResolver`,
  no plaintext secrets in Vaadin `StateNode`), and `COEXIST` cookie/namespace
  isolation.

Exact Maven coordinates, property keys, and version-specific APIs always defer
to the FlowKit release documentation in this repository.

## Try It Locally

The repository includes `flowkit-reference-app` demonstrating starter adoption
with PostgreSQL and Flyway:

```bash
cp .env.example .env
```

Set `APP_BOOTSTRAP_PASSWORD` in `.env`, then start the application:

```bash
docker compose --env-file .env up --build
```

Open `http://localhost:8080` and sign in with `admin` and that password.

## Technology

FlowKit uses Java 25, Spring Boot 4.x, and Vaadin Flow 25.x with the native
Vaadin Aura theme. See the
[Spring Boot compatibility matrix](docs/en/getting-started.md#spring-boot-compatibility)
for exact consumer versions covered by CI, and the [root POM](pom.xml) for
exact dependency versions.

## Documentation

| Topic | Summary | Guide |
| --- | --- | --- |
| Getting Started | BOM import, starter selection, database setup, and Boot compatibility matrix | [Read](docs/en/getting-started.md) |
| Shared Flow Runtime | Reverse-proxy path prefix, AOT `@FlowRoutePrototype`, and `FlowBeanResolver` | [Read](docs/en/runtime.md) |
| Session Failover | Multi-replica Lua-fenced Redis failover, `SessionScopeMatcher`, and view serialization | [Read](docs/en/session-failover.md) |
| Modules | Declaring `AdminModule`, views, translations, and production anchors | [Read](docs/en/modules.md) |
| Configuration | Complete `flowkit.*` property reference | [Read](docs/en/configuration.md) |
| Security | Local IAM, OIDC, external identity, and permission boundaries | [Read](docs/en/security.md) |
| Appearance | Vaadin Aura appearance and system/light/dark color schemes | [Read](docs/en/appearance.md) |
| Theme Policy | Shell boundaries and Aura-only token discipline | [Read](docs/en/theme-tokens.md) |
| Architecture | Module ownership, dependency direction, and full-replacement boundary | [Read](docs/en/architecture.md) |
| Deployment | Production frontend bundle, Docker, and AOT verification | [Read](docs/en/deployment.md) |
| Release Guide | Versioning and release workflow | [Read](docs/en/release-guide.md) |
| AI & Agent Skills | Recommended `using-flowkit` agent skill for adopting FlowKit | [domain-architecture-skills](https://github.com/huahill/domain-architecture-skills) |
| Requirements & Contributing | Repository baseline requirements and verification commands | [Requirements](docs/requirements.md) · [Contributing](docs/contributing.md) |

## Development and Verification

```bash
./mvnw -B -ntp verify
./mvnw -B -ntp -Pproduction verify
docker compose --env-file .env.example config
docker build -t flowkit:local .
```

## License

FlowKit is licensed under the [Apache License 2.0](LICENSE).

Vaadin is a trademark of Vaadin Ltd. This project is not affiliated with,
sponsored by, or endorsed by Vaadin Ltd.
