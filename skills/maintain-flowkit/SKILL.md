---
name: maintain-flowkit
description: Use when modifying the FlowKit repository itself, including module boundaries, Flow patterns, the default administration shell, Spring adapters, the BOM, the Spring Boot starter, production frontend anchors, or product documentation. Do not use for host applications that only consume FlowKit.
---

# Maintain FlowKit

## Purpose

Use this skill when changing this repository as the FlowKit product. It protects module ownership, starter and BOM semantics, production frontend anchors, and verification.

Do not apply it to a host application that only consumes FlowKit. Consumer guidance, including `using-flowkit` when that plugin is available, is not authority for changing this repository. Do not import JFoundry's multi-runtime, messaging, or framework-maintenance rules here. Spring Boot is the only runtime and Vaadin Flow is the only UI model.

`AGENTS.md` owns commit messages, theme governance, and product composition. Do not restate or weaken those rules here.

## Maintenance Workflow

1. Classify the task: contract, IAM use case, Flow pattern or web/bean primitive, Redis failover integration, default shell or system administration, Spring Security, JPA, JDBC, Boot error handling, Flow assembly, starter, BOM, reference app, documentation, or release compatibility.
2. Read only the matching reference:
   - `references/module-placement.md` before adding or moving code.
   - `references/starter-bom-and-anchors.md` before changing dependency management, starter contents, dynamic routes, or production anchors.
   - `references/verification.md` before choosing a Maven command.
3. Inspect the existing module and the test that already guards the same boundary.
4. Make the smallest change that keeps contracts, IAM use cases, Flow patterns/web primitives, and integration cores free of Spring, Redis drivers, and persistence details.
5. Add or update the focused test beside the affected module. The architecture tests are boundary enforcement, not optional style checks.
6. Run the narrowest `./mvnw` command from `references/verification.md`. Use the broader verify commands when a public API, starter dependency, BOM entry, auto-configuration, route registration, or production frontend behavior changed.
7. State the compatibility impact when changing published coordinates, starter dependencies, configuration properties, route registration, permission checks, or identity behavior.
8. Classify the downstream contract notice below. The product change is complete without opening another repository.
9. When module ownership, starter contents, or verification commands change, update the matching reference in the same change. If an English document changes and a Chinese counterpart exists, update both or say why one language is unaffected.

## Downstream Contract Notice

Record one line in the change report. Do not edit `huahill/domain-architecture-skills` from this repository.

- `downstream contract: none` when the change is a versioned fact. Coordinates, properties, signatures, sign-in modes, database products, and schema mechanics belong in this repository's documentation.
- `downstream contract: review` only when a duty every adopting application must follow is now false, or a new landing or anti-reinvention duty applies to every adopting application. Name that duty, not the new API or configuration. The review target is `skills/using-flowkit` in `huahill/domain-architecture-skills`.

## Non-Negotiable Boundaries

- Keep `flowkit-contracts`, `flowkit-iam`, `flowkit-flow`, and `flowkit-integrations/flowkit-failover-redis` independent of Spring, Lettuce, Jakarta Persistence, and Flyway.
- Keep Java and `AutoConfiguration.imports` in the capability module that owns the behavior. The starter is a dependency aggregate and has no main sources.
- Keep `flowkit-spring-jdbc` opt-in. Do not add it to the default starter.
- Put a repeated administration workflow in a `flowkit-flow` pattern. Do not copy it into the default shell or the reference app.
- Keep the reference app as proof that a normal application can adopt the starter. It does not own the default shell, theme, or system administration.
- Register product dynamic system views with `@Uses` on `DefaultMainLayout`. Consumer dynamic views subclass `AdminModuleViewAnchor`; they do not use `@Route`, and their anchor is neither a Spring bean nor an SPI service.
- Treat a different shell as a complete replacement. Do not add a setting that replaces an isolated header, navigation item, page, or style.
- Before adding a runtime, persistence, identity, file, or external-service adapter, record which contract port it implements, its dependency direction, failure semantics, configuration, and verification. Do not introduce that SDK into contracts, platform, or Flow without that decision.

## Source Documents

Prefer the current repository over this skill when they disagree, then update the skill:

- `AGENTS.md`
- `docs/en/architecture.md` and `docs/zh-CN/architecture.md`
- `docs/en/release-guide.md` and `docs/zh-CN/release-guide.md`
- `docs/en/theme-tokens.md` and `docs/zh-CN/theme-tokens.md`
- `docs/contributing.md`
- `docs/en/getting-started.md`, `docs/en/deployment.md`, `docs/en/security.md`, and their `docs/zh-CN/` counterparts
- the root `pom.xml`, `flowkit-bom/pom.xml`, and `flowkit-runtime/flowkit-spring/flowkit-admin-spring-boot-starter/pom.xml`
- `ArchitectureTest`, `AdministrationArchitectureTest`, `StarterDependencyTest`, and `ConsumerBomContractTest`

## Output Discipline

When reporting a product change, include:

- modules touched
- boundary decision made
- verification command run
- compatibility or migration impact
- downstream contract: `none` or `review`
