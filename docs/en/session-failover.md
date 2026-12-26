# FlowKit - Redis Fenced Session Failover

English | [简体中文](../zh-CN/session-failover.md)

`flowkit-failover-redis-spring-boot-starter` is an opt-in add-on starter that
provides multi-replica Vaadin Flow session failover over Redis without requiring
sticky sessions. It works for standalone Flow frontends, FlowKit administration
consoles, and coexisting admin + frontend deployments, and has **zero**
dependency on the admin shell, Spring Security, or JPA.

## Why Fenced Redis Sessions Instead of Standard Spring Session

Standard `Spring Session Data Redis` lacks an atomic lease-check-and-write Lua
hook, and its default `ON_SET_ATTRIBUTE` save mode misses in-place mutations on
Vaadin's `VaadinSession` / UI tree while `SaveMode.ALWAYS` causes lost updates
under concurrent requests.

FlowKit addresses these failure modes with `FencedRedisSessionRepository` and
`FlowSessionFailoverFilter`:

- **Lua atomic fencing**: acquires an exclusive per-session lease before
  reading, renews leases in the background for slow requests, and verifies the
  lease token atomically inside Lua on save (`SAVE_AND_RELEASE`) and delete
  (`DELETE_AND_RELEASE`). A stale node after a GC pause can never overwrite a
  takeover node's newer state.
- **Cross-version envelope degradation**: `SessionEnvelope` checks the
  configured `version` string before invoking `ObjectInputStream`. Rolling
  upgrades across incompatible UI versions degrade cleanly instead of throwing
  deserialization errors.
- **Static asset lock bypass**: `/VAADIN/**`, `/*/VAADIN/**`, `/aura/**`,
  `/actuator/**`, icons, and configured `bypass-paths` never contend for the
  session lock.
- **Fail-closed availability**: lease timeout or Redis outage returns HTTP `503`
  with `Cache-Control: no-store` and no redirect to `/admin/login`.

## Maven Dependency

Import `flowkit-bom` and add the opt-in starter alongside either
`flowkit-runtime-spring-boot-starter` or `flowkit-admin-spring-boot-starter`:

```xml
<dependency>
    <groupId>io.github.huahill</groupId>
    <artifactId>flowkit-failover-redis-spring-boot-starter</artifactId>
</dependency>
```

Redis connectivity reuses Spring Boot's standard `spring.data.redis.*`
configuration (Standalone, Sentinel, Cluster, SSL, pooling). When
`flowkit.session-failover.enabled=false` (the default), the starter stays
completely inert and does not touch Redis.

## Deployment Modes (`SessionScopeMatcher`)

| Mode | Use case | Default cookie & isolation |
| --- | --- | --- |
| `all` | Single-surface Vaadin Flow app (pure frontend or pure admin) | `FLOWKIT_SID` (`fk.*`), isolated from container `JSESSIONID` |
| `frontend-only` | Only frontend routes use Redis failover; admin/native sessions pass through | `FLOWKIT_FRONT_SID` (`fkf.*`), ignores foreign `JSESSIONID` |
| `admin-only` | Only admin routes use Redis failover; other traffic passes through | `FLOWKIT_ADMIN_SID` (`fka.*`) |
| `coexist` | Admin console and business frontend share one servlet container and browser | Dual cookies (`FLOWKIT_ADMIN_SID` / `FLOWKIT_FRONT_SID`), dual prefixes (`fka.` / `fkf.`), dual Redis namespaces (`admin:` / `frontend:`) |

Key safeguards built into `SessionScopeMatchers`:

- **Foreign cookie immunity**: dedicated scope cookies default to
  `passthrough-foreign-sessions=false` so stale or foreign `JSESSIONID` cookies
  from peer services on the same host never force failover routes back to
  node-local servlet memory.
- **Vaadin init routing**: `GET /admin/?v-r=init&location=...` resolves its
  logical route from `location` so shared-servlet frontend routes are never
  captured by broader admin patterns.
- **Gateway-prefix-aware `Referer` disambiguation**: automatically strips
  `flowkit.web.public-path-prefix` when matching same-origin `Referer` headers
  for shared-root UIDL callbacks, and supports `prefer-frontend-on-no-referer-callback`
  for `referrerpolicy="no-referrer"` embedded iframes.

## Example Configuration (`frontend-only` or `coexist`)

```yaml
spring:
  data:
    redis:
      host: redis.internal
      port: 6379

flowkit:
  web:
    public-path-prefix:
      path: /my-app
  session-failover:
    enabled: true
    mode: coexist
    # Default is "auto": derives a deterministic per-build version from
    # META-INF/build-info.properties (set <time>${maven.build.timestamp}</time> on Boot 4
    # for SNAPSHOT builds) and/or git.properties, falling back to "v1" when absent.
    # Set an explicit value (e.g. v1/v2) to manage cross-release invalidation manually.
    version: auto
    key-prefix: "my-app:session:"
    bypass-paths:
      - /api
      - /api/**
    frontend:
      path-patterns:
        - /admin/projects/*/environments
        - /admin/projects/*/environments/
    admin:
      path-patterns:
        - /admin
        - /admin/**
```

## View Serialization and Sensitive-State Checklist

All built-in FlowKit administration views (`DefaultMainLayout`, `UsersView`,
`RolesView`, `PermissionsView`, `AuditView`, `ExternalGrantsView`,
`DefaultHomeView`, `LoginView`) are serializable and re-resolve services via
`FlowBeanResolver`.

For your own business views:

1. Mark all Spring service fields and large transient read snapshots
   `transient`, and re-resolve services via `FlowBeanResolver`.
2. Ensure secondary dialogs, drawers, and row actions reload data on demand
   when `transient` snapshots are `null` after takeover deserialization.
3. **Never store plaintext credentials** (passwords, Bearer/access tokens, API
   keys) in Vaadin component state (`StateNode` text/properties), because
   `StateNode` values are serialized into Redis. Keep them out of persisted
   component state.
4. Keep `management.health.redis.enabled=false` if you want Kubernetes
   readiness probes to remain independent of transient Redis blips while
   failover endpoints return explicit `503`.
5. Avoid passing `this`-capturing lambdas or bound method references as
   `ValueProvider` to `Grid.addColumn(...)` on views that hold `Grid` or
   `Grid.Column` fields: Vaadin `Grid` wraps `ValueProvider` inside its own
   `SerializedLambda`, which can trigger a JDK cyclic-deserialization
   `ClassCastException` during failover. Use explicit non-lambda
   `ValueProvider` implementations and verify serialization from attached `UI`,
   `Grid`, and `Grid.Column` roots.
