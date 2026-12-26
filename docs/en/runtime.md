# FlowKit - Shared Flow Runtime

English | [简体中文](../zh-CN/runtime.md)

`flowkit-runtime-spring-boot-starter` provides the lightweight production runtime
shared by standalone Vaadin Flow business frontends and FlowKit administration
consoles. It has **zero** dependency on the admin shell, Spring Security, JPA,
Flyway, or Redis.

## When To Use

- You are building a standalone or host-embedded Vaadin Flow business UI and do
  not want the administration shell or IAM tables.
- You are deploying any Vaadin Flow application behind a path-stripping reverse
  proxy or gateway (for example `/rdc-ci/admin/*` forwarded as `/admin/*`).
- You enable Spring Boot AOT for standalone `@Route` views with constructor
  injection.
- You use `flowkit-admin-spring-boot-starter`, which already includes this
  starter transitively.

## Maven Dependency

Import `flowkit-bom` and add the runtime starter:

```xml
<dependency>
    <groupId>io.github.huahill</groupId>
    <artifactId>flowkit-runtime-spring-boot-starter</artifactId>
</dependency>
```

## Reverse-Proxy Public Path Prefix

When a reverse proxy strips a public path prefix before forwarding to the
servlet container, `server.servlet.context-path` cannot be used because the
servlet receives already-stripped paths. Without rewriting, same-host redirects
and container-issued `Set-Cookie` paths drop the public prefix.

Configure the static prefix (or a trusted forwarded-prefix header) in
`application.yml`:

```yaml
flowkit:
  web:
    public-path-prefix:
      path: /rdc-ci
      # Optional: trust a gateway header instead of a fixed path
      # header-name: X-Forwarded-Prefix
```

Behavior:

- **Inert by default**: when both `path` and `header-name` are empty,
  `PublicPathPrefixFilter` passes requests through untouched.
- **Filter ordering**: runs at `Ordered.HIGHEST_PRECEDENCE + 1` (after
  `ForwardedHeaderFilter`, before Spring Security and session failover) so
  security redirects and root-scoped `Set-Cookie` headers are rewritten before
  commitment.
- **Container session cookie path**: when a static `path` is configured, a
  `ServletContextInitializer` also aligns the servlet container's
  `SessionCookieConfig` path at startup.

## Spring Boot AOT Standalone `@Route` Views

In AOT-processed Spring Boot builds, standalone `@Route` or `@Layout` views
with constructor arguments fail at runtime with `NoSuchMethodException` if
Vaadin's `SpringInstantiator` cannot resolve a prototype Spring bean definition
and constructor reflection hints.

Annotate standalone Flow route views with `@FlowRoutePrototype`:

```java
@FlowRoutePrototype
@Route(value = "projects/:projectId/environments", autoLayout = false)
public final class ProjectEnvironmentsView extends Div {
    public ProjectEnvironmentsView(EnvironmentQueryService queryService) {
        // ...
    }
}
```

`@FlowRoutePrototype` marks the view as `@Component` + `@Scope("prototype")`.
`FlowRouteAotProcessor` validates at build time that `@Route` / `@Layout` beans
are not singletons and registers public constructor reflection hints for AOT.

## Deserialization Bean Resolution (`FlowBeanResolver`)

When external session failover is enabled, Vaadin views are serialized across
nodes. Spring services and transient read snapshots must be declared
`transient` and never serialized into Redis.

Use `FlowBeanResolver` to lazily re-resolve `transient` Spring beans on the
takeover node:

```java
private transient EnvironmentQueryService queryService;

private EnvironmentQueryService queryService() {
    if (queryService == null) {
        queryService = FlowBeanResolver.resolve(EnvironmentQueryService.class);
    }
    return queryService;
}
```

See [Session Failover](session-failover.md) for the complete serialization and
sensitive-state checklist.
