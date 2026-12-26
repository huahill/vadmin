# Release Guide

FlowKit publication coordinate: `io.github.huahill:flowkit-admin-spring-boot-starter`.

English | [简体中文](../../zh-CN/dev/release-guide.md)

## Scope

This guide defines the `0.2.0` release. The release delivers
`flowkit-admin-spring-boot-starter` as the supported adoption artifact: default shell
and theme, system administration, module assembly, and the Spring adapters
needed by a consumer.

## Spring Boot consumer verification

For the release commit, check every [Spring Boot consumer job](../../../.github/workflows/verify.yml)
and both Maven verification modes. Record the results with the release evidence.
Keep the [consumer matrix](../user/getting-started.md#spring-boot-compatibility)
in sync with CI. The table below records an earlier release.

## Historical compatibility baseline

| Area | `0.2.0` verified baseline | Release boundary |
| --- | --- | --- |
| JDK | Java 25 | Java 25 is required to build and run a consumer. |
| Build tool | Maven Wrapper 4.0.0-rc-7 | A Maven GA upgrade is independent work. |
| Runtime | Spring Boot 4.1.1 | Spring Boot is the only supported runtime. |
| UI | Vaadin Flow 25.3.1 | Flow is the only UI model; Hilla, React, Vue, and TypeScript are excluded. |
| Database and migration | PostgreSQL 18 Compose baseline, Flyway 13.7.0 | Testcontainers coverage is not an additional deployment promise. |
| Appearance | Aura; system/light/dark | Aura plus color-scheme selection preserve the same Flow, permission, module, and i18n contracts. |
| UI locales | `zh-CN`, `en-US` | FlowKit and consumer module resources must support both locales. |
| External identity | Opt-in standard OIDC authorization-code login | Provider lifecycle, SCIM, SAML, LDAP, MFA, tenant, and data-scope policies remain consumer concerns. |

Any Java, Maven, Spring Boot, or Vaadin upgrade needs a dedicated pull request,
updated compatibility evidence, and both normal and production verification.

## Consumer Upgrade Rules

1. Update all `io.github.huahill` dependencies to the same target
   version. Do not mix released artifacts with snapshot siblings.
2. Run the consumer with Java 25 and import `flowkit-bom` at the same version.
   The BOM aligns the FlowKit modules and Vaadin dependencies; do not also define
   a Vaadin version or import `vaadin-bom`. `flow-maven-plugin` is a plugin, so
   the BOM cannot manage it. Its version must equal the Flow version managed by
   the Vaadin platform BOM imported by that `flowkit-bom` release. That Flow
   version can be a newer patch than the platform number. Do not use the
   platform number or the historical baseline in the table above as the plugin
   version.
3. Review Flyway migrations against a production-like database copy. Apply
   each migration once and never rewrite an applied migration.
4. Keep the documented module contract: `AdminModule` metadata, declared
   permissions, routes, icon keys, `zh-CN` and `en-US` resources, prototype
   view beans without `@Route`, and one `AdminModuleViewAnchor` subclass with a `@Uses` anchor for each consumer dynamic view. Do not put those anchors on the Spring Boot application class.
5. Keep the FlowKit default shell, theme, and system administration unless the
   consumer intentionally replaces the complete shell with its own
   `AdminHostLayout`, `AppShellConfigurator`, and stylesheets.
6. Preserve external secrets and deployment configuration. Changing
   `APP_BOOTSTRAP_PASSWORD` does not reset an existing `admin` account.
7. Re-run authorization, locale, appearance, and representative business-flow
   tests. OIDC consumers must also verify their existing-local-account mapping.

## Release Checklist

Run this in a clean checkout of the intended release commit and record command
output, tool versions, image digest, release commit, and tag.

### Source And Documentation

- [ ] `git status --short` is empty after intentional generated-artifact cleanup.
- [ ] `git diff --check` has no output.
- [ ] README, architecture, quick start, extension, and release guides agree
  that `flowkit-admin` supplies the default shell, theme, and system
  administration.
- [ ] Current guides contain no retired example-domain references or claims
  that a normal consumer must provide a shell or default `AdminHostLayout`.
- [ ] The root `pom.xml` has the release version and first-party reactor
  artifacts resolve to that exact version.
- [ ] Licenses, third-party notices, and vendored icon attribution remain in
  source and release archives.

### Verification And Packaging

```bash
./mvnw -B -ntp verify
./mvnw -B -ntp -Pproduction verify
docker compose --env-file .env.example config
docker build -t flowkit:1.0.0 .
```

- [ ] Both Maven commands complete with `BUILD SUCCESS`.
- [ ] Unit, architecture, Testcontainers, OIDC, baseline browser, and visual
  profile browser suites report zero failures and errors.
- [ ] Production output contains the FlowKit system pages and consumer dynamic
  module routes without the Vaadin development server.
- [ ] Compose configuration renders without unresolved variables.
- [ ] The image starts as a non-root runtime against a fresh PostgreSQL 18
  service using externally supplied credentials.
- [ ] A reviewer signs in, changes locale and light/dark mode, opens Users,
  Roles, Permissions, and Audit, then confirms a permission-filtered consumer
  module page under Aura and the selected color scheme.

## Publication

The `release` Maven profile requires a non-SNAPSHOT version, attaches source
and Javadoc archives, signs every publication file with GPG, and uses the Maven
Central Publisher Portal. Development and CI stay on the checked-in Maven 4
wrapper. Reactor source POMs stay on model `4.1.0`: parent coordinates are
inferred from `<parent/>`, and subprojects are declared with `<subprojects>`.
Maven Central does not accept that build model. Publication leaves the source
model unchanged and deploys only a disposable tree. The tree is rewritten to
model `4.0.0`, `<subprojects>` becomes `<modules>`, and each empty `<parent/>`
receives the coordinates of the POM at its `relativePath`. Apache Maven 3.9.16
runs the Central `deploy` from that tree. The generated tree is never committed
or tagged.

The supported publication path starts by pushing an annotated stable tag,
`vX.Y.Z`, with no prerelease suffix. That push runs `Dispatch stable release`,
which has no Central or signing secrets. The dispatcher checks that the tag is
annotated and reachable from `main`, then starts the trusted `Publish Release`
workflow on `main` with that exact `release_tag`. The release job is bound to
the `vadmin` environment, so that environment's secrets are available in
addition to repository secrets, and a maintainer approves the environment
before Maven Central publication. `Publish Release` rejects a run whose
workflow ref is not `refs/heads/main`: it always uses the reviewed workflow
definition, then checks out the immutable tag as its source.

A prerelease tag such as `v0.5.0-RC1` does not start the dispatcher. For a
prerelease, or to retry a publication, run `Publish Release` manually from the
Actions page on `main` and pass the exact `release_tag`. Approve the `vadmin`
environment again for that run.

Before the first publication, configure these protected, never
source-controlled values:

- `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD`: Maven Central Portal
  publishing credentials. They are also used for SNAPSHOT publication.
- `GPG_PRIVATE_KEY`: ASCII-armored private signing key.
- `GPG_PASSPHRASE`: signing key passphrase.

After a successful `Verify` workflow, create and push an annotated `vX.Y.Z`
tag from the verified release commit. A stable tag starts publication
automatically, as described above. The workflow verifies that the tag is
annotated, clean, reachable from `main`, and matches the root Maven version.
It signs and verifies the full reactor with the Maven 4 wrapper. When Central
does not already contain the starter, it downloads Apache Maven 3.9.16, builds
the disposable publication tree from the tagged source, and deploys that tree.
It requires the Central Publisher to report a deployment ID, waits until the
starter POM is publicly downloadable, and resolves that artifact from a clean
Maven consumer repository. Only then does it create or update the GitHub
Release, using the annotated tag `vX.Y.Z` as the release title, and upload
Central deployment evidence.

After a successful stable release, `Prepare next SNAPSHOT` opens a pull
request that increments only the root POM patch version, for example from
`0.5.0` to `0.5.1-SNAPSHOT`. Review and merge that pull request before
continuing development. The workflow does not push to `main`, does not publish
artifacts, and skips prerelease tags. A release started by the tag dispatcher
also starts this preparation from the trusted publish workflow, because GitHub
does not deliver `workflow_run` for a run that `GITHUB_TOKEN` started. A
release started manually from the Actions page still uses the `workflow_run`
trigger. The repository must allow GitHub Actions to create pull requests;
these workflows do not approve or merge their own pull requests.

Do not move a tag after Central has accepted its version. Before a version is
published, replacing a mistaken tag is acceptable, but the final tag must be
annotated and point at the exact verified release commit.

For an exceptional local publication, credentials belong in the local Maven
`settings.xml` server entry named `central`; never commit them. Install Apache
Maven 3.9.16 separately and deploy the disposable tree with that `mvn`.
`./mvnw -Pproduction,release deploy` does not publish to Central: the wrapper
can sign the reactor, but Central rejects the model `4.1.0` build POM.

```bash
scripts/generate-maven3-publication-tree.sh /tmp/flowkit-maven3-publication
cd /tmp/flowkit-maven3-publication
mvn -B -T 1 -Pproduction,release -DskipTests -DskipITs deploy
```

The profile waits for Central Portal publication to complete. Then verify a
clean consumer resolves `io.github.huahill:flowkit-admin-spring-boot-starter:0.2.0`.

## SNAPSHOT Publication

Central Portal must have SNAPSHOT publishing enabled for the
`io.github.huahill` namespace. The `Snapshot` GitHub Actions workflow runs
automatically for non-documentation pushes to `main` and can also be started
manually. It uses the `vadmin` environment and the same
`MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD` secrets as the release
workflow.

The workflow reads the root Maven version and deploys only when it ends with
`-SNAPSHOT`. It uses the standard Maven deploy lifecycle and the Central Portal
snapshots repository without the release profile or GPG signing.

Maven 4 binds the server id `central` to `https://repo.maven.apache.org`. The
snapshot deploy therefore uses a separate server id, `central-snapshots`, and
settings must declare a repository with that same id at the snapshots URL.
Reusing `central` omits the credentials and Central responds with HTTP 401:

```bash
./mvnw -B -ntp -DskipTests deploy \
  -DaltDeploymentRepository=central-snapshots::https://central.sonatype.com/repository/maven-snapshots/
```

The ordinary `Verify` workflow remains the build and test gate for every
`main` push. SNAPSHOTs are mutable development artifacts and must not be used
as production release substitutes.

Consumers must explicitly enable the Central Portal snapshots repository:

```xml
<repositories>
  <repository>
    <id>central-portal-snapshots</id>
    <url>https://central.sonatype.com/repository/maven-snapshots/</url>
    <releases>
      <enabled>false</enabled>
    </releases>
    <snapshots>
      <enabled>true</enabled>
    </snapshots>
  </repository>
</repositories>
```

## Post-Release Record

Record the release version and tag, commit SHA, verification date,
Java/Maven/Spring Boot/Vaadin versions, command results, image digest, known
limitations, and links to release notes and staged or published artifacts.
Keep the record in the release system, not in source-control secrets or local
shell history.
