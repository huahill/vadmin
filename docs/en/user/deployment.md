# Deployment

English | [简体中文](../../zh-CN/user/deployment.md)

FlowKit is a regular Spring Boot library — deploy your application the way you
already do. This guide covers the FlowKit-specific concerns to check before
production.

## Database

FlowKit manages its own tables through Flyway and validates them with
`ddl-auto: validate`. Make sure your production PostgreSQL is reachable and
that Flyway can run before Hibernate initializes.

```yaml
spring:
  datasource:
    url: jdbc:postgresql://db.example:5432/flowkit
    username: flowkit
    password: ${DATABASE_PASSWORD}
  jpa:
    hibernate:
      ddl-auto: validate
```

Never rewrite a Flyway migration that has reached any environment. Fix schema
or data issues by adding the next versioned migration. Validate migrations
and rollback plans against a production data copy before upgrading.

## Secrets

Provide all sensitive values through the runtime platform's secret mechanism,
not in image layers or Compose files:

- `DATABASE_PASSWORD` — your PostgreSQL credentials.
- `APP_BOOTSTRAP_PASSWORD` — only required on the first start of an empty
  database to create the initial `admin` account.

Changing `APP_BOOTSTRAP_PASSWORD` after the initial start has no effect on
existing accounts. See [Security](security.md) for the bootstrap account
behavior.


## Production Frontend

`flowkit-bom` manages the `flow-server-production-mode` version. A Maven BOM
cannot manage a plugin, so the production frontend plugin still needs an
explicit version. Set `flow.version` to the `com.vaadin:flow-server` version
managed by that BOM. It can be a newer Flow patch than the Vaadin platform
number, and it is not a second Vaadin baseline for the consumer to maintain.

Resolve the managed version from a module that imports `flowkit-bom`:

```bash
./mvnw dependency:tree -Dincludes=com.vaadin:flow-server
```

```xml
<properties>
  <!-- The com.vaadin:flow-server version managed by flowkit-bom. -->
  <flow.version><!-- resolved Flow version --></flow.version>
</properties>
<profile>
  <id>production</id>
  <dependencies>
    <dependency>
      <groupId>com.vaadin</groupId>
      <artifactId>flow-server-production-mode</artifactId>
    </dependency>
  </dependencies>
  <build>
    <plugins>
      <plugin>
        <groupId>com.vaadin</groupId>
        <artifactId>flow-maven-plugin</artifactId>
        <version>${flow.version}</version>
        <executions>
          <execution>
            <goals>
              <goal>build-frontend</goal>
            </goals>
            <phase>compile</phase>
          </execution>
        </executions>
      </plugin>
    </plugins>
  </build>
</profile>
```

## Container

If you containerize your application, use a JRE base image and run as a
non-root user. FlowKit itself does not require any special container
configuration — it is a standard Spring Boot fat JAR.

For reference, the FlowKit repository `Dockerfile` builds with a JDK stage and
runs the final image on a JRE as UID `10001` with `SPRING_PROFILES_ACTIVE=prod`.
You can use it as a template for your own Dockerfile.

## Backup And Recovery

FlowKit persists access-control and audit data in PostgreSQL. A restore must
include the database and its Flyway schema history. If your business modules
store files or other external data, document and rehearse their backup and
recovery separately before switching production.
