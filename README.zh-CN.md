# FlowKit

简体中文 | [English](README.md)

**面向 Spring Boot 与 Vaadin Flow 的生产级应用套件：前后台共用运行时底座、可选 Redis 围栏多副本接管与开箱即用管理后台。**

FlowKit 提供模块化、按需组合的 Spring Boot Starter，帮助团队用 Java 和
[Vaadin Flow](https://vaadin.com/docs/latest/flow) 同时构建**业务前台 UI** 与
**企业级管理后台**。纯前台、单副本后台与前后台共存的多副本部署都只引入自己需要的依赖。

## 为什么做 FlowKit

在生产环境落地 Vaadin Flow 应用（无论是内部管理控制台，还是嵌入现有门户的业务前台），
往往都会重复撞上同一批基础能力缺口：

- **前后台共享的生产运行底座**：反向代理裁剪路径前缀改写（例如外网 `/rdc-ci/admin/*`
  转发给后端 `/admin/*`）、Spring Boot AOT 下带构造参数的独立 `@Route` 原型装配、以及
  故障接管反序列化后的 `transient` Bean 重解析。
- **多副本无粘性会话高可用**：Kubernetes 多副本部署需要 Lua 原子围栏 Redis 会话接管、
  慢请求后台续租、跨版本信封安全降级、静态资源绕过锁，以及前后台/同域多服务之间的独立
  Cookie 与命名空间隔离。
- **开箱即用的管理后台套件**：内部管理端反复需要登录认证、RBAC、用户/角色/权限/审计
  页面、响应式 Vaadin Aura 导航与统一的 `DataWorkspace` 列表/编辑交互模式。

FlowKit 将这三层清晰拆分为统一 BOM（`flowkit-bom`）和零多余传递依赖的独立 Starter。

## 多 Starter 组合与依赖边界

导入 `flowkit-bom` 后，按应用形态只选择需要的 Starter：

| 应用形态 | 依赖组合（统一通过 `flowkit-bom` 对齐） | 依赖边界保证 |
| --- | --- | --- |
| **纯 Vaadin 业务前台（单副本）** | `flowkit-runtime-spring-boot-starter` | **不含**管理壳层、Spring Security、JPA/Flyway 与 Redis |
| **纯 Vaadin 业务前台（多副本）** | `flowkit-runtime-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | **不含**管理壳层、Spring Security、JPA/Flyway 与 IAM 表 |
| **仅管理后台（单副本）** | `flowkit-admin-spring-boot-starter` | 自动含轻量运行时底座（网关前缀/AOT），**不含 Redis** |
| **前后台共存多副本** | `flowkit-admin-spring-boot-starter` + `flowkit-failover-redis-spring-boot-starter` | 内置系统视图支持序列化恢复 + 前后台独立 Cookie 与 Redis 命名空间隔离 |

## 核心能力

| 层次 | 开箱即用的能力 |
| --- | --- |
| **共享 Flow 运行底座** | 反向代理公共路径前缀改写（`flowkit.web.public-path-prefix.*`）、独立 `@Route` 的 `@FlowRoutePrototype` 与 AOT 构造器提示、反序列化 `FlowBeanResolver`。 |
| **可选 Redis 围栏接管** | Lua 原子租约 `FencedRedisSessionRepository`、慢请求续租、跨版本信封安全降级、静态资源绕过锁、可插拔 `SessionScopeMatcher`（`all`/`frontend-only`/`admin-only`/`coexist`）与独立于 `JSESSIONID` 的专用 Cookie。 |
| **管理后台套件** | 本地登录与可选 OIDC/外部身份、RBAC、可序列化的用户/角色/权限/审计/外部授权页面、原生 Vaadin Aura 布局（系统/浅色/深色）、`AdminModule` 模块装配与统一 `DataWorkspace` 页面模式。 |
| **运行诊断** | 请求关联 ID 与符合 RFC 9457 的 HTTP Problem Details（`urn:flowkit:error:*`）。 |

## 架构概览

FlowKit 将前后台共享运行底座、可选 Redis 围栏故障接管、管理后台产品与无框架核心契约清晰分层；
业务前台与管理后台共用同一套生产运行底座和高可用会话能力。

![FlowKit 分层模块架构](docs/diagrams/flowkit-architecture.svg)

| 层次 | 主要职责 |
| --- | --- |
| 版本清单 | `flowkit-bom` 对齐已发布的 FlowKit 模块与 Vaadin 版本（不管理 Spring Boot）。 |
| 前后台共享底座 | `flowkit-flow`（运行时无关 Web/Bean 原语）+ `flowkit-spring-runtime` + `flowkit-runtime-spring-boot-starter`：反向代理裁剪前缀改写、Spring Boot AOT 独立 `@Route` 原型支持与反序列化 Bean 解析。零 Admin、Security、JPA、Redis 依赖。 |
| 可选多副本高可用 | `flowkit-integrations/flowkit-failover-redis`（无框架核心与 `RedisSessionStoreClient` SPI）+ `flowkit-spring-failover-redis` + `flowkit-failover-redis-spring-boot-starter`：Lua 原子围栏 Redis 会话接管、慢请求续租、自动/跨版本信封降级、静态资源绕过锁与 `SessionScopeMatcher` Cookie/命名空间隔离。零 Admin、Security、JPA 依赖。 |
| 管理后台接入 | `flowkit-admin-spring-boot-starter` 聚合 `flowkit-runtime-spring-boot-starter`、`flowkit-admin` 及安全、JPA、Boot、Flow 适配器（不含 Redis 与 JDBC）。 |
| 管理产品 | `flowkit-admin` 拥有默认布局、全局工具以及可序列化的系统管理页面（用户、角色、权限、审计、外部授权）。 |
| Spring Boot 集成 | `flowkit-spring-flow` 装配模块，`flowkit-spring-security` 集成认证，`flowkit-spring-boot` 处理关联 ID 与 HTTP 错误。 |
| 持久化 | `flowkit-spring-jpa` 提供默认 IAM 和审计存储；`flowkit-spring-jdbc` 是面向使用方自行管理表结构的可选 IAM 适配器。 |
| 可复用核心 | `flowkit-contracts` 定义契约，`flowkit-iam` 实现 RBAC 用例与端口，`flowkit-flow` 提供 Flow 页面模式、导航元数据、视图守卫、`PublicPathPrefixFilter` 与 `FlowBeanResolver`。 |

契约、IAM、Flow 与 Redis 故障接管核心模块不依赖 Spring、Lettuce 与 Jakarta Persistence，
架构测试持续守护这些边界。
具体依赖方向与扩展点见[架构说明](docs/zh-CN/architecture.md)。

## 快速接入路径

### 1. 业务前台（独立或嵌入宿主，支持多副本）

引入 `flowkit-runtime-spring-boot-starter`（多副本场景额外引入
`flowkit-failover-redis-spring-boot-starter`）：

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

反向代理前缀、AOT 装配与 `SessionScopeMatcher` 详见[共享 Flow 运行底座](docs/zh-CN/runtime.md)与
[Redis 会话故障接管](docs/zh-CN/session-failover.md)。

### 2. 管理后台（`AdminModule`）

导入 `flowkit-bom` 并添加 `flowkit-admin-spring-boot-starter`，通过 `AdminModule`
Bean 声明业务管理页面：

![AdminModule 声明、校验与装配流程](docs/diagrams/flowkit-module-flow.svg)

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

将 `InventoryView` 注册为原型作用域 Spring Bean（不加 `@Route`），并声明生产前端锚点：

```java
@Uses(InventoryView.class)
public final class InventoryFrontendAnchor extends AdminModuleViewAnchor {
}
```

完整示例、依赖与生产锚点规则见[快速开始](docs/zh-CN/getting-started.md)与[模块开发](docs/zh-CN/modules.md)。

## 权限如何工作

业务模块声明 `inventory:item:read`、`inventory:item:update` 等权限码，组成统一权限目录。
FlowKit 按权限过滤导航并拦截受保护页面路由，`PermissionProtectedView` 在视图进入前检查权限。
业务服务与命令在读取敏感数据或变更状态前仍须独立执行服务层授权校验。

详见[安全说明](docs/zh-CN/security.md)。

## AI 与 Agent 集成

如果你的团队使用 AI 编程助手（如 Claude Code、Codex、Cursor、Antigravity 等）
开发或维护基于 FlowKit 的应用，推荐配合安装
[`domain-architecture-skills`](https://github.com/huahill/domain-architecture-skills)，
并启用其中的 **`using-flowkit`** 技能。

`domain-architecture-skills` 是面向设计与编码期的独立 Agent 技能插件，**不是**
FlowKit 的运行时或 Maven 依赖。在下游业务项目中启用 `using-flowkit` 后，它会自动
引导 AI Agent 遵守 FlowKit 的工程边界：

- **按形态最小化选型**：根据应用形态准确选择 `runtime`、`admin`、`runtime + failover-redis`
  或 `coexist` 组合，避免向纯前台引入 Admin/Security/JPA，或向单副本引入 Redis。
- **Spring Boot 与 AOT 装配**：规范配置 `flowkit.*` 命名空间、反向代理
  `public-path-prefix` 改写、Spring Boot AOT 下带构造参数的 `@FlowRoutePrototype`
  独立路由，以及 `AdminModuleViewAnchor` 的 `@Uses` 生产前端锚点。
- **模块与页面模式**：统一声明 `AdminModule` 元数据、权限码、双语国际化资源包与
  `DataWorkspace` 页面交互。
- **生产红线护栏**：强制执行 Vaadin Aura 零 Lumo 约束、多副本会话序列化规范
  （`transient` 服务 + `FlowBeanResolver` 重解析、严禁把明文凭据写入 Vaadin
  `StateNode`）以及前后台 `COEXIST` Cookie/命名空间隔离。

具体版本的 Maven 坐标、配置键和 API 细节仍始终以当前所选 FlowKit 版本的官方文档为准。

## 本地体验

仓库附带 `flowkit-reference-app` 参考应用（基于 PostgreSQL 与 Flyway）：

```bash
cp .env.example .env
```

在 `.env` 中设置 `APP_BOOTSTRAP_PASSWORD`，然后启动：

```bash
docker compose --env-file .env up --build
```

访问 `http://localhost:8080`，使用 `admin` 和该密码登录。

## 技术栈

FlowKit 使用 Java 25、Spring Boot 4.x 和 Vaadin Flow 25.x，默认直接使用原生 Vaadin Aura。
CI 覆盖的具体版本见 [Spring Boot 兼容性矩阵](docs/zh-CN/getting-started.md#spring-boot-兼容性)，
精确依赖版本见[根 POM](pom.xml)。

## 文档导航

| 主题 | 内容概览 | 文档 |
| --- | --- | --- |
| 快速开始 | BOM 导入、多 Starter 选型、数据库配置与 Boot 兼容性矩阵 | [阅读](docs/zh-CN/getting-started.md) |
| 共享 Flow 运行底座 | 反向代理前缀改写、AOT `@FlowRoutePrototype` 与 `FlowBeanResolver` | [阅读](docs/zh-CN/runtime.md) |
| 会话故障接管 | 多副本 Lua 围栏 Redis 接管、`SessionScopeMatcher` 与视图序列化安全 | [阅读](docs/zh-CN/session-failover.md) |
| 模块开发 | `AdminModule` 声明、视图注册、国际化与生产前端锚点 | [阅读](docs/zh-CN/modules.md) |
| 配置参考 | `flowkit.*` 全量配置项说明 | [阅读](docs/zh-CN/configuration.md) |
| 安全说明 | 本地认证、OIDC、外部身份与权限边界 | [阅读](docs/zh-CN/security.md) |
| 外观配置 | Vaadin Aura 外观与系统/浅色/深色配色方案 | [阅读](docs/zh-CN/appearance.md) |
| 主题策略 | 壳层边界与 Aura 零 Lumo 约束 | [阅读](docs/zh-CN/theme-tokens.md) |
| 架构说明 | 模块归属、依赖方向与整壳替换边界 | [阅读](docs/zh-CN/architecture.md) |
| 部署指南 | 生产前端打包、Docker 与 AOT 验证 | [阅读](docs/zh-CN/deployment.md) |
| 发布指南 | 版本管理与发布流程 | [阅读](docs/zh-CN/release-guide.md) |
| AI 与 Agent 技能 | 推荐配合的 `using-flowkit` AI 辅助接入技能 | [domain-architecture-skills](https://github.com/huahill/domain-architecture-skills) |
| 需求与贡献 | 仓库基线需求与本地验证命令 | [需求文档](docs/requirements.md) · [贡献指南](docs/contributing.md) |

## 开发与验证

```bash
./mvnw -B -ntp verify
./mvnw -B -ntp -Pproduction verify
docker compose --env-file .env.example config
docker build -t flowkit:local .
```

## 开源许可

FlowKit 使用 [Apache License 2.0](LICENSE) 开源许可证。

Vaadin 是 Vaadin Ltd. 的商标。本项目与 Vaadin Ltd. 无隶属、赞助或背书关系。
