# FlowKit - Architecture

FlowKit publication coordinate: `io.github.huahill:flowkit-admin-spring-boot-starter`.

English | [简体中文](../zh-CN/architecture.md)

## Scope

FlowKit is a production-oriented baseline for Java internal
applications. Release 1 supports Java 25, Spring Boot 4.x, Vaadin Flow 25.x,
PostgreSQL, and Flyway SQL migrations. Spring Boot is the only runtime and
Vaadin Flow is the only UI programming model.

The reusable core remains independent of Spring, JPA, Flyway, and application
business types. The `flowkit-admin` default administration module composes the Spring
adapters into a useful default experience; a consuming application owns its
business domain and deployment configuration.

## Module Ownership

![FlowKit layered module architecture](../diagrams/flowkit-architecture.svg)

| Module | Responsibility |
| --- | --- |
| `flowkit-contracts` | Framework-free identity, authorization, audit, error, and file contracts. |
| `flowkit-iam` | Framework-free RBAC use cases and storage/audit ports. |
| `flowkit-flow` | Spring-free Flow patterns, route guards, module metadata, `PublicPathPrefixFilter`, `ActiveUidlHeartbeatRequestHandler`, and `FlowBeanResolver`. |
| `flowkit-integrations/flowkit-failover-redis` | Runtime-neutral fenced Redis session failover core (Lua atomic leases, background renewal, auto/cross-version envelopes, `SessionScopeMatcher`, `RedisSessionStoreClient` SPI). Zero Spring or Redis driver dependencies. |
| `flowkit-spring-runtime` | Thin Spring Boot runtime adapter: `PublicPathPrefixAutoConfiguration`, `FlowBeanResolverBridge`, `@FlowRoutePrototype` + AOT reflection hints. Zero Admin, Security, JPA, or Redis dependencies. |
| `flowkit-runtime-spring-boot-starter` | Shared lightweight runtime starter for standalone frontend or admin applications. |
| `flowkit-spring-failover-redis` | Thin Spring Boot + Spring Data Redis adapter (`SpringDataRedisSessionStoreClient`, `SessionFailoverProperties`, `FlowSessionFailoverAutoConfiguration`) over `flowkit-failover-redis`. Zero Admin, Security, or JPA dependencies. |
| `flowkit-failover-redis-spring-boot-starter` | Opt-in failover starter shared by standalone frontend, admin, or coexisting deployments. |
| `flowkit-spring-security` | Local authentication and optional standards-based OIDC adapter. |
| `flowkit-spring-jpa` | JPA/Flyway RBAC and audit adapters. |
| `flowkit-spring-jdbc` | Opt-in JDBC IAM account/session lookup, audit, management storage and first-admin initialization for host-migrated MySQL or PostgreSQL schemas. |
| `flowkit-spring-boot` | Correlation and Problem Details configuration. |
| `flowkit-spring-flow` | Module assembly, dynamic routes, composite translations, and locale preference. |
| `flowkit-admin` | Default shell and theme, serializable system administration UI and translations, and the default `AdminModule`. |
| `flowkit-admin-spring-boot-starter` | Consumer-facing dependency composition for Spring Boot admin adoption (includes runtime starter; zero Redis, zero JDBC). |
| `flowkit-bom` | Consumer-imported bill of materials for the published FlowKit modules and the Vaadin line. It does not manage Spring Boot. |
| `flowkit-reference-app` | Thin starter consumer, launch configuration, seed data, and browser acceptance coverage. |

`flowkit-admin` supplies the complete default administration experience, home page,
and the Users, Roles, Permissions, and Audit administration module;
`flowkit-admin-spring-boot-starter` aggregates it with `flowkit-runtime-spring-boot-starter` and the Spring adapters as the
adoption dependency. `flowkit-reference-app`
does not own a copied baseline; it proves that a normal application can depend
on the starter and contribute only its own functionality.

## Default Consumer Path

```text
Consumer application
  -> flowkit-admin-spring-boot-starter
       -> flowkit-runtime-spring-boot-starter (public path prefix, AOT route support)
       -> flowkit-admin (default shell/theme and serializable system administration)
       -> Spring security, JPA, Boot, and Flow adapters
  -> (optional) flowkit-failover-redis-spring-boot-starter
  -> consumer AdminModule beans and Flow view beans
```

A normal consumer imports `flowkit-bom`, configures its datasource and Flyway migration location,
depends on `flowkit-admin-spring-boot-starter`, and starts the application. It receives
local login, the permission-filtered shell, Users, Roles, Permissions, Audit,
`zh-CN`/`en-US` translations, system/light/dark color schemes, and the Aura
appearance without defining a layout, theme, or system pages.

The default administration shell is a FlowKit product responsibility. It supplies
responsive navigation, global utilities, system administration, accessibility,
and shared page workflows instead of asking business modules to assemble a Flow
application from primitive layout components. Business modules contribute only
domain data, commands, permissions, translations, and the domain-specific
content of a page. When a repeated administration workflow is missing, it
belongs in a FlowKit Flow pattern rather than being rebuilt independently by
every consumer. FlowKit is not a low-code page builder and does not determine a
domain page's content.

Business features are declared as `AdminModule` beans. Each page has stable
metadata, a required permission, a route, an icon key, a Flow view type, and
two message bundles. At startup `flowkit-spring-flow` validates module IDs, page
IDs, routes, permissions, navigation groups, and translation resources, then
assembles one permission catalog, `AdminModuleRegistry`, composite
`I18NProvider`, and dynamic route registration.

Navigation is a projection of assembled pages filtered by authorization. A
route guard also checks direct navigation before the view is constructed; use
cases authorize mutations again. Navigation controls improve the user
experience, while the use-case check is the authoritative boundary.

## Default Experience And Appearance

The default appearance preserves native Vaadin Aura. FlowKit may compose a
complete administration experience through public APIs on `AppLayout`,
`SideNav`, `MenuBar`, `Avatar`, `Notification`, and Flow layout components. It
must not register global CSS that changes Aura's appearance, override component
`part`s, or introduce color, radius, spacing, density, or notification token
systems. Structural composition and recreating a visual language are different
responsibilities.

Modules consume the shared Flow patterns; they do not register a global theme
or mutate global theme properties. System, light, and dark modes use only
`ColorScheme` and `Page.setColorScheme()`.

Dynamic routes need a static production frontend anchor. Flow's production scanner does not visit a Spring Boot application class. A consumer subclasses `AdminModuleViewAnchor` and declares `@Uses(ThatView.class)` once on that subclass for each dynamic business view. The subclass is not a Spring bean and is not registered through SPI. The view itself has no `@Route`: the assembled module metadata is the source of route registration.

## Intentional Full Replacement

The default path is all-or-nothing baseline ownership. A consumer that needs a
different shell may deliberately provide `AdminHostLayout` and own its
`AppShellConfigurator` and stylesheet configuration. That is a complete shell
replacement, not a way to replace selected default pages or styles.

The consumer still uses `AdminModuleRegistry`, module assembly, permissions,
route guards, and the composite translation provider. It must supply a coherent
layout and production anchors for all dynamic views it composes. Consumers that
do not need this boundary should use the FlowKit default unchanged.

## Operations And Evolution

Flyway runs before JPA-backed adapters. Local-password login is the baseline;
OIDC is an optional standard authorization-code adapter that maps an external
identity to an existing enabled local account. It does not provision accounts,
assign roles, synchronize groups, or expose provider tokens to Flow modules.

FlowKit records audit outcomes for authentication and administration,
propagates correlation IDs, and maps HTTP failures to RFC 9457 Problem Details.
Deferred areas include multi-tenancy, data-scope authorization, SAML/LDAP/MFA,
SCIM, non-Spring runtimes, a workflow engine, low-code UI construction, and
runtime loading of arbitrary views.
