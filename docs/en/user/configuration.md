# Configuration Reference

English | [简体中文](../../zh-CN/user/configuration.md)

All settings are ordinary Spring Boot properties. Only the datasource is
required; everything else has a working default.

## Product Settings

| Property | Default | Purpose |
| --- | --- | --- |
| `flowkit.brand.name` | `FlowKit` | Product name shown on the login page and in the shell brand area. Blank values fall back to the default. |
| `flowkit.shell.workplace-enabled` | `true` | Shows or hides the built-in workplace home entry. |

```yaml
flowkit:
  brand:
    name: Inventory Operations
  shell:
    workplace-enabled: true
```

## Identity And Access

| Property | Default | Purpose |
| --- | --- | --- |
| `flowkit.local-iam.enabled` | `true` | Enables the built-in local IAM: username/password login and the Users, Roles, Permissions, and Audit administration module. Disable it only when the host application provides its own identity and authorization beans. |
| `flowkit.system-admin.enabled` | Follows `flowkit.local-iam.enabled` | Independently enables Users, Roles, Permissions, and Audit. With host-provided identity, supply `AdministrationStore` and `AccessControlRepository`; the default services and pages are reused. |
| `flowkit.local-iam.table-prefix` | `flowkit` | Prefix for the six local IAM tables. The default produces `flowkit_users` and its siblings. A blank value is rejected and does not fall back to unprefixed names. |
| `flowkit.jdbc.enabled` | `false` | Opt into complete JDBC IAM persistence and initial admin bootstrap on an existing schema. Replaces host identity/audit storage beans. |
| `flowkit.jdbc.table-prefix` | `flowkit` | Prefix for all six JDBC IAM tables; validated as a SQL identifier. |
| `flowkit.jdbc.uuid-storage` | `string` | `string` for MySQL VARCHAR(36); `native` for PostgreSQL UUID and JSONB metadata. |
| `flowkit.bootstrap.password` | Unset | First admin password for JDBC IAM; falls back to APP_BOOTSTRAP_PASSWORD, or `change-me` only in dev. Existing passwords are never reset. |
| `flowkit.oidc.registration-id` | `oidc` | The Spring Security client registration used by the optional OIDC login. The registration itself is standard `spring.security.oauth2.client.*` configuration. |

OIDC login maps an authenticated external identity to an existing, enabled
local account. It never provisions accounts or synchronizes roles; see the
[Security](security.md) guide.

## First Administrator

| Property | Source | Purpose |
| --- | --- | --- |
| `flowkit.bootstrap.password` | usually `${APP_BOOTSTRAP_PASSWORD}` | Password assigned to the initial `admin` account when the database is empty. The `development` profile falls back to `change-me`; any other profile refuses to start on an empty database without it. |

The bootstrap password is only used to create the first administrator. It
never resets an existing account, and changing it later has no effect on
existing users.

## Database

FlowKit expects standard Spring Boot datasource configuration plus Flyway.
`ddl-auto: validate` is recommended; FlowKit owns its schema through
migrations.

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/inventory
    username: inventory
    password: change-me
  jpa:
    hibernate:
      ddl-auto: validate
  flyway:
    locations: classpath:db/migration
```

Keep consumer migrations in a location separate from FlowKit's own migrations
and never rewrite a migration that has reached any environment. See the
[Deployment](deployment.md) guide for backup and migration operations.

Local IAM tables use the `flowkit` prefix by default: `flowkit_users`,
`flowkit_roles`, `flowkit_permissions`, `flowkit_user_roles`,
`flowkit_role_permissions`, and `flowkit_audit_entries`. Setting
`flowkit.local-iam.table-prefix: ci` produces the `ci_users` family instead.
A missing value means `flowkit`. An empty or whitespace-only value is rejected;
it is neither trimmed nor treated as “no prefix”.

`V1` still creates the original unprefixed tables, and `V2` only renames them
with `ALTER TABLE ... RENAME TO`. A fresh database that already contains a
business `users` table therefore still conflicts; that is intentional, so
FlowKit does not attach to someone else's table. Constraint and index names,
such as `uk_users_username`, stay unchanged. Once `V2` has reached an
environment the prefix is frozen: changing it later makes
`ddl-auto: validate` fail because Hibernate looks for the new names.

## Gateway Public Path Prefix (`flowkit-runtime-spring-boot-starter`)

| Property | Default | Purpose |
| --- | --- | --- |
| `flowkit.web.public-path-prefix.enabled` | `true` | Master toggle. Rewriting remains inert until `path` or `header-name` resolves to a non-empty prefix. |
| `flowkit.web.public-path-prefix.path` | `""` | Public path prefix stripped by a reverse proxy (for example `/rdc-ci`). |
| `flowkit.web.public-path-prefix.header-name` | `""` | Optional trusted forwarded prefix header (for example `X-Forwarded-Prefix`). |
| `flowkit.web.public-path-prefix.rewrite-redirects` | `true` | Rewrites same-host and root-relative `Location` headers. |
| `flowkit.web.public-path-prefix.rewrite-cookies` | `true` | Rewrites root-scoped (`Path=/`) `Set-Cookie` headers and cookies. |
| `flowkit.web.public-path-prefix.rewrite-session-cookie-path` | `true` | Configures servlet container session cookie path at startup when a static `path` is set. |

## Fenced Redis Session Failover (`flowkit-failover-redis-spring-boot-starter`)

Redis connectivity uses standard Spring Boot `spring.data.redis.*` properties.

| Property | Default | Purpose |
| --- | --- | --- |
| `flowkit.session-failover.enabled` | `false` | Enables Lua-fenced Redis session failover. Completely inert when `false`. |
| `flowkit.session-failover.mode` | `ALL` | Built-in scope strategy: `ALL` (`FLOWKIT_SID`), `FRONTEND_ONLY` (`FLOWKIT_FRONT_SID`), `ADMIN_ONLY` (`FLOWKIT_ADMIN_SID`), or `COEXIST` (isolated admin & frontend cookies/namespaces). Overridable via a custom `SessionScopeMatcher` bean. |
| `flowkit.session-failover.prefer-frontend-on-no-referer-callback` | `true` | In `COEXIST` mode, routes shared-root Vaadin callbacks without a `Referer` header (such as `no-referrer` embedded iframes) to the frontend scope when both admin and frontend cookies are present. |
| `flowkit.session-failover.version` | `v1` | Envelope schema version checked before Java deserialization during rolling upgrades. |
| `flowkit.session-failover.key-prefix` | `flowkit:session:` | Redis key prefix for session data and lease locks. |
| `flowkit.session-failover.session-ttl` | `8h` | Redis session TTL. |
| `flowkit.session-failover.lease-duration` | `15s` | Per-request Redis lock lease duration (minimum `200ms`). |
| `flowkit.session-failover.lease-renew-interval` | `5s` | Background renewal interval for slow requests. |
| `flowkit.session-failover.lock-acquire-timeout` | `5s` | Maximum wait for an active request lease before returning HTTP 503. |
| `flowkit.session-failover.bypass-paths` | `[]` | Additional Ant path patterns bypassing the session lock (static Vaadin/Aura assets and `/actuator/**` always bypass). |
