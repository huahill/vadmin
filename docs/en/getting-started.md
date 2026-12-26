# Getting Started

English | [简体中文](../zh-CN/getting-started.md)

FlowKit ships modular starters behind one BOM (`flowkit-bom`). Follow this
guide for an **administration console** (`flowkit-admin-spring-boot-starter`),
or jump straight to [Shared Flow Runtime](runtime.md) for a **standalone
business frontend** (`flowkit-runtime-spring-boot-starter`) and
[Session Failover](session-failover.md) for **multi-replica Redis failover**
(`flowkit-failover-redis-spring-boot-starter`).

Add `flowkit-admin-spring-boot-starter` to an existing Spring Boot application
and start it. You get sign-in with a bootstrap administrator, permission-filtered
navigation, the default shell and theme, the Users, Roles, Permissions, and Audit
administration module, `zh-CN` and `en-US` locales, and light/dark color schemes.
You do not need to build a layout, theme, or system pages — FlowKit provides them.

> **AI-assisted adoption**: If you work with an AI coding agent, you can install
> [`domain-architecture-skills`](https://github.com/huahill/domain-architecture-skills)
> and use its `using-flowkit` skill to guide starter selection, `AdminModule`
> declarations, AOT wiring, and multi-replica failover setup.

## Prerequisites

- A Spring Boot application built with Java 25.
- No separate Vaadin version. The `flowkit-bom` import below brings the Vaadin
  Flow line verified with this FlowKit release.

If your application does not yet use Vaadin Flow, the starter brings it in
transitively. FlowKit does not include Hilla, React, or TypeScript.

The default local IAM (Users, Roles, Permissions, Audit) needs a PostgreSQL
database — FlowKit manages its own schema through Flyway. If your application
already uses PostgreSQL, point FlowKit at it (step 2). If you bring your own
identity and authorization, disable local IAM with
`flowkit.local-iam.enabled=false` and no database is required.

## Spring Boot compatibility

Keep your application's Spring Boot parent or dependency management. It selects Spring
Framework and Spring Security. `flowkit-bom` aligns FlowKit and Vaadin. Avoid overriding
individual Spring libraries to match the versions used to build FlowKit.

The [Verify workflow](../../.github/workflows/verify.yml) builds FlowKit once and
tests the same JARs in standalone Java 25 applications with these Boot BOMs.

| Spring Boot | Spring Framework | Spring Security |
| --- | --- | --- |
| `4.0.7` | 7.0.8 | 7.0.6 |
| `4.1.2` | 7.0.10 | 7.1.2 |
| `4.2.0` | 7.1.0 | 7.2.0 |

Each job checks the runtime version and artifact origin, starts the application with
PostgreSQL, and exercises administrator bootstrap, audit queries, permission assembly,
transactional grants and the default layout. Browser, OIDC and production builds run
on the project's own Boot baseline. These checks cover the listed combinations only.
For another patch or a dependency override, verify startup and the features your
application uses. Consult the guide at the tag you consume for release-specific coverage.

## 1. Add The Dependency

Import the BOM, then declare the starter. `${flowkit.version}` is the only
version a consumer writes. Do not also define `vaadin.version` or import
`vaadin-bom`.

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.github.huahill</groupId>
      <artifactId>flowkit-bom</artifactId>
      <version>${flowkit.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency>
    <groupId>io.github.huahill</groupId>
    <artifactId>flowkit-admin-spring-boot-starter</artifactId>
  </dependency>
</dependencies>
```

If your application declares `@EnableVaadin` explicitly, add the FlowKit root
package so Vaadin discovers the default shell and system views. This is
Vaadin's route-discovery requirement, not custom shell composition:

```java
@EnableVaadin({"com.example.inventory", "io.github.huahill.flowkit"})
@SpringBootApplication
public class InventoryApplication {
}
```

For `spring-boot:run` development, also add Vaadin's optional development
server directly. It is intentionally not transitive and is excluded from the
production artifact:

```xml
<dependency>
  <groupId>com.vaadin</groupId>
  <artifactId>vaadin-dev</artifactId>
  <optional>true</optional>
</dependency>
```

The production frontend plugin cannot be managed by a BOM. See
[Deployment](deployment.md).

## 2. Point At Your PostgreSQL

FlowKit works with a standard Spring Boot datasource. If your application
already configures PostgreSQL, no extra database setup is needed — FlowKit
manages its own tables through Flyway, alongside any migrations you already
have:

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

Keep your migrations in a location separate from FlowKit's own and never
rewrite a migration that has reached any environment. See the
[Deployment](deployment.md) guide for migration operations.

## 3. Start The Application

On an empty database, set `APP_BOOTSTRAP_PASSWORD` once; the initial `admin`
account receives that password. Changing it later does not reset an existing
account.

```bash
APP_BOOTSTRAP_PASSWORD='replace-this-secret' ./mvnw -B -ntp spring-boot:run
```

Open `http://localhost:8080` and sign in as `admin`. That is the complete
baseline — no shell, theme, or system pages to build.

Optionally set the product name shown on the login page and in the shell without replacing the
layout:

```yaml
flowkit:
  brand:
    name: Inventory Operations
```

Every other property has a working default; see the
[Configuration Reference](configuration.md) when you need to tune something.

## Try The Reference Application

The repository includes a thin consumer application that demonstrates the
adoption path end-to-end. It is not part of the starter — it proves that a
normal application can depend on the starter and contribute only its own
functionality.

```bash
cp .env.example .env
docker compose --env-file .env up --build
```

Open `http://localhost:8080` and sign in with `admin` and the value of
`APP_BOOTSTRAP_PASSWORD` in `.env`.

## Next Steps

- Add business pages with the [Modules](modules.md) guide.
- Review the [Security](security.md) model before production.
- Deploy with the [Deployment](deployment.md) guide.
- Change the look with the [Appearance](appearance.md) guide.

Only a deliberate full shell replacement needs a consumer `AdminHostLayout`
and `AppShellConfigurator`.
