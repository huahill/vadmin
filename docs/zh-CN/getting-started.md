# 快速开始

简体中文 | [English](../en/getting-started.md)

FlowKit 在统一 BOM（`flowkit-bom`）下提供按需组合的 Starter。本文演示接入**管理后台**
（`flowkit-admin-spring-boot-starter`）；如果你只需构建**独立/嵌入式业务前台**，请直接查阅
[共享 Flow 运行底座](runtime.md)（`flowkit-runtime-spring-boot-starter`）；需要**多副本
Redis 故障接管**请叠加[会话故障接管](session-failover.md)（`flowkit-failover-redis-spring-boot-starter`）。

向已有的 Spring Boot 应用添加 `flowkit-admin-spring-boot-starter` 并启动，即可获得：
引导管理员登录、按权限过滤的导航、默认外壳与主题、Users/Roles/Permissions/Audit 系统管理模块、
`zh-CN` 与 `en-US` 语言以及浅色/深色配色方案。你不需要构建布局、主题或系统页面——FlowKit 提供了它们。

> **AI 辅助接入**：如果使用 AI 编程助手，推荐配合安装
> [`domain-architecture-skills`](https://github.com/huahill/domain-architecture-skills)
> 中的 `using-flowkit` 技能，自动遵循 Starter 选型、`AdminModule` 声明、AOT 装配与多副本故障接管规范。

## 前置条件

- 基于 Java 25 的 Spring Boot 应用。
- 不需要另外声明 Vaadin 版本。下面的 `flowkit-bom` 会带入与这版 FlowKit 一起验证过的 Vaadin Flow。

如果你的应用尚未使用 Vaadin Flow，starter 会传递引入。FlowKit 不包含 Hilla、
React 或 TypeScript。

默认的本地 IAM（Users、Roles、Permissions、Audit）需要 PostgreSQL 数据库——
FlowKit 通过 Flyway 管理自己的表结构。如果你的应用已经使用 PostgreSQL，直接指向
它（第 2 步）。如果你自带身份与授权，用 `flowkit.local-iam.enabled=false` 关闭
本地 IAM，则不需要数据库。

## Spring Boot 兼容性

沿用应用自己的 Spring Boot 父项目或依赖管理，由它选择 Spring Framework 和 Spring Security
版本。`flowkit-bom` 负责统一 FlowKit 和 Vaadin 版本。无需为匹配 FlowKit 的构建环境单独覆盖各个 Spring 依赖。

[Verify 工作流](../../.github/workflows/verify.yml) 构建一次 FlowKit，再让独立的 Java 25
应用分别导入下列 Boot BOM，使用同一套 FlowKit JAR 验证。

| Spring Boot | Spring Framework | Spring Security |
| --- | --- | --- |
| `4.0.7` | 7.0.8 | 7.0.6 |
| `4.1.2` | 7.0.10 | 7.1.2 |
| `4.2.0` | 7.1.0 | 7.2.0 |

每组检查运行时版本和制品来源，使用 PostgreSQL 启动应用，验证管理员初始化、审计查询、
权限装配、事务内授权和默认布局。浏览器、OIDC 和生产构建验证使用项目自身的 Boot 基线。
矩阵仅覆盖列出的组合。如果应用使用其他补丁版本或单独覆盖依赖，请在应用内验证启动和所用功能。
已发布版本的覆盖范围以对应 Git 标签下的指南为准。

## 1. 添加依赖

导入 BOM 后再声明 starter。`${flowkit.version}` 是使用方需要写的唯一版本；不要再定义
`vaadin.version`，也不要自己导入 `vaadin-bom`。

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

如果应用显式声明了 `@EnableVaadin`，请加入 FlowKit 根包，让 Vaadin 发现默认外壳
与系统视图。这是 Vaadin 的路由发现要求，不是自行组装外壳：

```java
@EnableVaadin({"com.example.inventory", "io.github.huahill.flowkit"})
@SpringBootApplication
public class InventoryApplication {
}
```

通过 `spring-boot:run` 开发时，还需直接声明 Vaadin 的可选开发服务器。它有意不
传递，且不进入生产制品：

```xml
<dependency>
  <groupId>com.vaadin</groupId>
  <artifactId>vaadin-dev</artifactId>
  <optional>true</optional>
</dependency>
```

生产包里的前端插件不能由 BOM 管理，见[部署与运维](deployment.md)。

## 2. 指向你的 PostgreSQL

FlowKit 使用标准 Spring Boot 数据源。如果你的应用已经配置了 PostgreSQL，无需额外
的数据库设置——FlowKit 通过 Flyway 管理自己的表，与你已有的迁移并列运行：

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

使用方的迁移应与 FlowKit 自身的迁移放在不同位置，且不得改写已进入任何环境的
迁移。迁移操作见[部署与运维](deployment.md)。

## 3. 启动应用

空数据库首次启动时设置一次 `APP_BOOTSTRAP_PASSWORD`，初始 `admin` 账户使用该
密码。之后更改不会重置已有账户。

```bash
APP_BOOTSTRAP_PASSWORD='replace-this-secret' ./mvnw -B -ntp spring-boot:run
```

访问 `http://localhost:8080`，以 `admin` 登录。这就是完整的基线——无需构建外壳、
主题或系统页面。

可选地设置登录页和外壳中展示的产品名称，无需替换布局：

```yaml
flowkit:
  brand:
    name: 库存运营台
```

其余属性均有可用默认值；需要调优时参见[配置参考](configuration.md)。

## 体验参考应用

仓库内附带一个精简的使用方应用，端到端演示接入路径。它不属于 starter——它证明
普通应用只需依赖 starter 并贡献自身功能即可运行。

```bash
cp .env.example .env
docker compose --env-file .env up --build
```

访问 `http://localhost:8080`，用 `admin` 和 `.env` 中的 `APP_BOOTSTRAP_PASSWORD`
登录。

## 下一步

- 用[模块开发](modules.md)指南添加业务页面。
- 上线前阅读[安全说明](security.md)。
- 用[部署与运维](deployment.md)指南完成部署。
- 用[外观配置](appearance.md)调整外观。

只有有意完全替换外壳时，使用方才需要提供 `AdminHostLayout` 和
`AppShellConfigurator`。
