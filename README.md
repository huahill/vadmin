# FlowKit

English | [简体中文](README.zh-CN.md)

**Build your admin application in Java.**

FlowKit is a batteries-included administration framework for Spring Boot and
[Vaadin Flow](https://vaadin.com/docs/latest/flow). It brings authentication,
role-based access control, user management, audit logs, and a responsive
application shell to your Java application.

Start with a working admin interface, then add your business features using
Java views and Spring services. FlowKit provides the shared navigation and
page patterns, so your team can focus on the workflows that matter to your
business.

## Why FlowKit?

Internal tools often need the same foundation: authentication, navigation,
access control, user administration, audit trails, and consistent ways to
browse and edit data. Rebuilding these for every application takes time away
from the business workflows your team needs to deliver.

FlowKit provides that foundation as Maven dependencies. Your application owns
its domain logic and business views; FlowKit supplies the shared administration
experience. Business pages use Vaadin Flow's server-side Java programming
model and can call your Spring services directly. Vaadin's tooling builds the
frontend resources for production.

## What You Get

| Capability | Included |
| --- | --- |
| Authentication and access control | Local login, role-based permissions, permission-filtered navigation, and protected page routes. |
| System administration | Built-in Users, Roles, Permissions, and Audit pages. |
| Application shell | Responsive navigation, a user menu, and a configurable product name. |
| Common page patterns | Page headers, toolbars, data workspaces, detail dialogs, and loading, empty, and failure states. |
| Business modules | Register Java views, navigation, permissions, and translations together through `AdminModule`. |
| Language and appearance | English and Simplified Chinese, the Vaadin Aura theme, and system, light, and dark color schemes. |
| Operational diagnostics | Request correlation IDs and RFC 9457 Problem Details for HTTP errors. |

Use FlowKit for internal tools, operations consoles, and business administration
applications where your team already works with Java and Spring Boot.

## Your Application and FlowKit

| Your application contributes | FlowKit provides |
| --- | --- |
| Domain logic, Spring services, and business commands | Shared identity, authorization, and audit contracts. |
| Java business views built with the shared Flow patterns | The application shell, navigation, and system administration pages. |
| Module metadata: pages, permissions, and translations | Startup validation, route registration, permission-filtered navigation, and combined translations. |
| Deployment configuration and authentication integration | Spring Boot adapters, a starter, and a BOM for dependency alignment. |

Normal adoption starts with the default product shell. Configure its display
name and contribute business modules as your application grows.

## Add FlowKit to Your Application

Import `flowkit-bom` and add `flowkit-admin-spring-boot-starter` to your Spring Boot
application. The starter provides the default shell and system administration;
you contribute your business pages as Java views and `AdminModule` beans.

Module metadata connects a business page to its route, navigation group,
permission, and translations. For example, this bean in a module configuration
declares an inventory page:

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

Register `InventoryView` as a prototype-scoped Spring bean. FlowKit registers
its route from the module metadata; the view does not declare `@Route`.
Provide the module's translation resources and an anchor for the production
frontend build:

```java
@Uses(InventoryView.class)
public final class InventoryFrontendAnchor extends AdminModuleViewAnchor {
}
```

The module follows three stages:

1. **Declare** pages, routes, permissions, navigation groups, and message bundles.
2. **Validate at startup**: reject duplicate module IDs, page IDs, routes,
   permission codes, and bundle names; check metadata references and required
   default translations.
3. **Assemble** the permission catalog, routes, navigation, and combined
   translation provider from the validated declarations.

This catches configuration mistakes before someone encounters a broken page.
See [Getting Started](docs/en/user/getting-started.md) for dependencies and
database setup, and [Modules](docs/en/user/modules.md) for the complete example,
imports, view registration, translations, and production anchor requirements.

## Starters and Dependency Combinations

FlowKit 1.0 ships a single BOM (`flowkit-bom`) and modular starters so standalone
frontend applications, single-replica admin applications, and coexisting multi-replica
deployments each pull only what they need:

| Application shape | Dependencies (aligned via `flowkit-bom`) | Dependency boundary |
| --- | --- | --- |
| **Admin console (single replica)** | `flowkit-admin-spring-boot-starter` | Includes lightweight runtime (gateway prefix rewriting & AOT support), **zero Redis** |
| **Standalone Flow frontend (multi-replica)** | `flowkit-runtime-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | **Zero** Admin shell, Spring Security, JPA/Flyway, or IAM tables |
| **Coexisting Admin + Frontend (multi-replica)** | `flowkit-admin-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | Serializable built-in system views + scope-isolated Redis failover cookies |

## Architecture

FlowKit separates the shared Flow runtime, optional fenced Redis failover,
administration product, and reusable contracts/use cases. The default shell belongs
to FlowKit; the reference application demonstrates how a normal application consumes it.

| Area | Modules and responsibilities |
| --- | --- |
| Consumer BOM | `flowkit-bom` aligns published FlowKit modules and the Vaadin line (never manages Spring Boot). |
| Shared runtime | `flowkit-spring-runtime` + `flowkit-runtime-spring-boot-starter`: reverse-proxy public path prefix rewriting (`flowkit.web.public-path-prefix.*`), Spring Boot AOT standalone `@Route` prototype bean support, and deserialization bean resolution. Zero Admin, Security, JPA, or Redis dependencies. |
| Opt-in HA failover | `flowkit-spring-failover-redis` + `flowkit-failover-redis-spring-boot-starter`: Lua-fenced Redis session takeover (`flowkit.session-failover.*`), slow-request lease renewal, cross-version envelope degradation, static asset lock bypass, and pluggable `SessionScopeMatcher` with cookie/namespace isolation. Zero Admin, Security, or JPA dependencies. |
| Administration starter | `flowkit-admin-spring-boot-starter` aggregates `flowkit-runtime-spring-boot-starter`, `flowkit-admin`, security, JPA, Boot, and Flow adapters (zero Redis, zero JDBC). |
| Administration product | `flowkit-admin` owns the default shell, global utilities, and serializable system administration pages (Users, Roles, Permissions, Audit, External Grants). |
| Spring Boot integration | `flowkit-spring-flow` assembles modules; `flowkit-spring-security` integrates authentication; `flowkit-spring-boot` handles request correlation and HTTP errors. |
| Persistence | `flowkit-spring-jpa` provides default IAM and audit storage; `flowkit-spring-jdbc` is an opt-in IAM adapter for host-managed schemas. |
| Reusable core | `flowkit-contracts` defines contracts; `flowkit-platform` implements RBAC use cases and ports; `flowkit-flow` provides Vaadin Flow patterns, navigation metadata, and view guards. |

The contracts, platform, and Flow modules do not depend on Spring or Jakarta
Persistence. The Flow module uses Vaadin Flow. Architecture tests enforce
these boundaries. Spring Boot is the currently supported runtime.

Read the [architecture guide](docs/en/dev/architecture.md) for dependency
direction and extension points.

## Access Control

Business modules declare permission codes such as `inventory:item:read` and
`inventory:item:update`. These declarations form the permission catalog;
administrators assign permissions to roles and roles to users.

FlowKit filters navigation and checks access to registered page routes.
`PermissionProtectedView` also offers a permission check before entering a
view. Business services and commands must enforce authorization before
reading protected data or changing state; hiding navigation or a button does
not replace that check.

See [Security](docs/en/user/security.md) for local authentication, optional
OIDC integration, authorization changes, and deployment considerations.

## Try It Locally

The repository includes a reference application that demonstrates adopting
FlowKit in a Spring Boot application. With Docker installed, run these commands
from your checkout:

```bash
cp .env.example .env
```

Set `APP_BOOTSTRAP_PASSWORD` in `.env`, then start the application:

```bash
docker compose --env-file .env up --build
```

Open `http://localhost:8080` and sign in with `admin` and that password.
The reference application uses the same starter and module integration path
as a consuming application.

## Technology

FlowKit uses Java 25, Spring Boot 4.x and Vaadin Flow 25.x.
See the [Spring Boot compatibility matrix](docs/en/user/getting-started.md#spring-boot-compatibility)
for the exact consumer versions covered by CI.
The default interface uses Vaadin Aura. The reference application uses
PostgreSQL and Flyway and includes a Docker deployment example.

See the [root POM](pom.xml) for exact dependency versions.

## Documentation

**User guides**

| Guide | Link |
| --- | --- |
| Getting Started | [Read](docs/en/user/getting-started.md) |
| Modules | [Read](docs/en/user/modules.md) |
| Configuration | [Read](docs/en/user/configuration.md) |
| Appearance | [Read](docs/en/user/appearance.md) |
| Security | [Read](docs/en/user/security.md) |
| Deployment | [Read](docs/en/user/deployment.md) |

**Developer guides**

| Guide | Link |
| --- | --- |
| Architecture | [Read](docs/en/dev/architecture.md) |
| Theme Policy | [Read](docs/en/dev/theme-tokens.md) |
| Release Guide | [Read](docs/en/dev/release-guide.md) |
| Requirements | [Read](docs/dev/requirements.md) |
| Contributing | [Read](docs/dev/contributing.md) |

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
