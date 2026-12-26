# 配置参考

简体中文 | [English](../../en/user/configuration.md)

所有配置都是普通的 Spring Boot 属性。只有数据源是必需项，其余配置都有可用默认值。

## 产品设置

| 属性 | 默认值 | 用途 |
| --- | --- | --- |
| `flowkit.brand.name` | `FlowKit` | 登录页和外壳品牌区展示的产品名称，留空回退默认值。 |
| `flowkit.shell.workplace-enabled` | `true` | 显示或隐藏内置的工作台首页入口。 |

```yaml
flowkit:
  brand:
    name: 库存运营台
  shell:
    workplace-enabled: true
```

## 身份与访问

| 属性 | 默认值 | 用途 |
| --- | --- | --- |
| `flowkit.local-iam.enabled` | `true` | 启用内置本地 IAM：用户名/密码登录以及 Users、Roles、Permissions、Audit 系统管理模块。仅当宿主应用自行提供身份与授权 Bean 时才应关闭。 |
| `flowkit.system-admin.enabled` | 跟随 `flowkit.local-iam.enabled` | 独立启用用户、角色、权限、审计页面。自有身份模式提供 `AdministrationStore` 和 `AccessControlRepository` 后可复用默认服务及页面。 |
| `flowkit.local-iam.table-prefix` | `flowkit` | 本地 IAM 六张表的前缀。默认写成 `flowkit_users` 这一组；空字符串会被拒绝，不会退回没有前缀的表名。 |
| `flowkit.jdbc.enabled` | `false` | 在已有表结构上启用完整 JDBC IAM 存储和初始管理员引导，宿主不再提供身份或审计存储 Bean。 |
| `flowkit.jdbc.table-prefix` | `flowkit` | JDBC IAM 六张表统一前缀，按 SQL 标识符校验。 |
| `flowkit.jdbc.uuid-storage` | `string` | MySQL VARCHAR(36) 使用 `string`；PostgreSQL UUID 和 JSONB 使用 `native`。 |
| `flowkit.bootstrap.password` | 未配置 | JDBC IAM 首个管理员密码，回退到 APP_BOOTSTRAP_PASSWORD；仅 dev 使用默认 change-me，已有密码不会重置。 |
| `flowkit.oidc.registration-id` | `oidc` | 可选 OIDC 登录使用的 Spring Security 客户端注册 ID。注册本身是标准的 `spring.security.oauth2.client.*` 配置。 |

OIDC 登录只会将已认证的外部身份映射到已有且启用的本地账户，不会创建账户或同步角色；
详见[安全说明](security.md)。

## 首个管理员

| 属性 | 来源 | 用途 |
| --- | --- | --- |
| `flowkit.bootstrap.password` | 通常为 `${APP_BOOTSTRAP_PASSWORD}` | 数据库为空时创建初始 `admin` 账户所用的密码。`development` profile 回退为 `change-me`；其他 profile 在空数据库启动时缺少该值会拒绝启动。 |

引导密码只用于创建第一个管理员，不会重置已有账户，事后修改对已有用户没有影响。

## 数据库

FlowKit 使用标准 Spring Boot 数据源配置加 Flyway。建议 `ddl-auto: validate`；
FlowKit 的表结构完全由迁移管理。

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

使用方迁移应与 FlowKit 自身迁移放在不同位置，且不得改写已进入任何环境的迁移。
备份与迁移操作见[部署与运维](deployment.md)。

本地 IAM 默认使用 `flowkit` 前缀，物理表名是 `flowkit_users`、`flowkit_roles`、
`flowkit_permissions`、`flowkit_user_roles`、`flowkit_role_permissions`、
`flowkit_audit_entries`。`flowkit.local-iam.table-prefix: ci` 会改成 `ci_users` 这一组。
未配置时按 `flowkit` 处理；空字符串和纯空白直接拒绝，不会裁剪，也不会退回没有前缀的名字。

`V1` 仍先创建没有前缀的 `users` 等表，`V2` 只执行 `ALTER TABLE ... RENAME TO`。
全新库如果已经有业务表 `users`，迁移仍会冲突；这是故意的，避免接到别人的表上。
约束名和索引名保持不变，例如 `uk_users_username`。迁移进入任何环境后前缀即冻结：
之后再改这项配置，Hibernate 会按新表名做 `ddl-auto: validate` 并失败。

## 网关裁剪前缀改写（`flowkit-runtime-spring-boot-starter`）

| 属性 | 默认值 | 用途 |
| --- | --- | --- |
| `flowkit.web.public-path-prefix.enabled` | `true` | 总开关。默认未配置 `path` 与 `header-name` 时不生效。 |
| `flowkit.web.public-path-prefix.path` | `""` | 反向代理/网关裁剪的对外路径前缀（例如 `/rdc-ci`）。 |
| `flowkit.web.public-path-prefix.header-name` | `""` | 可选的可信前缀请求头名称（例如 `X-Forwarded-Prefix`）。 |
| `flowkit.web.public-path-prefix.rewrite-redirects` | `true` | 是否改写同主机与根相对 `Location` 重定向头。 |
| `flowkit.web.public-path-prefix.rewrite-cookies` | `true` | 是否改写根路径（`Path=/`）的 `Set-Cookie` 与 Cookie 路径。 |
| `flowkit.web.public-path-prefix.rewrite-session-cookie-path` | `true` | 配置静态 `path` 时是否在启动阶段同步设置容器会话 Cookie 路径。 |

## 有围栏的 Redis 会话故障接管（`flowkit-failover-redis-spring-boot-starter`）

Redis 连接直接复用 Spring Boot 标准 `spring.data.redis.*` 配置。

| 属性 | 默认值 | 用途 |
| --- | --- | --- |
| `flowkit.session-failover.enabled` | `false` | 是否开启 Lua 原子围栏 Redis 会话故障接管；默认关闭且不访问 Redis。 |
| `flowkit.session-failover.mode` | `ALL` | 内置作用域策略：`ALL`（`FLOWKIT_SID`）、`FRONTEND_ONLY`（`FLOWKIT_FRONT_SID`）、`ADMIN_ONLY`（`FLOWKIT_ADMIN_SID`）或 `COEXIST`（前后台 Cookie 与命名空间完全隔离）；也可注册自定义 `SessionScopeMatcher` Bean 覆盖。 |
| `flowkit.session-failover.prefer-frontend-on-no-referer-callback` | `true` | 在 `COEXIST` 模式下，共享根路径 Vaadin 回调缺少 `Referer`（如 `referrerpolicy="no-referrer"` 嵌入式 iframe）且同时携带前后台 Cookie 时，优先归属前台作用域。 |
| `flowkit.session-failover.version` | `v1` | 信封版本标识；跨版本滚动升级时在反序列化前安全降级。 |
| `flowkit.session-failover.key-prefix` | `flowkit:session:` | Redis 会话数据与租约锁键前缀。 |
| `flowkit.session-failover.session-ttl` | `8h` | Redis 会话生存时间。 |
| `flowkit.session-failover.lease-duration` | `15s` | 单请求 Redis 租约锁时长（最小 `200ms`）。 |
| `flowkit.session-failover.lease-renew-interval` | `5s` | 慢请求后台自动续租间隔。 |
| `flowkit.session-failover.lock-acquire-timeout` | `5s` | 并发抢锁超时时间，超时返回 HTTP 503。 |
| `flowkit.session-failover.bypass-paths` | `[]` | 额外绕过会话锁的 Ant 路径模式（`/VAADIN/**`、`/aura/**`、`/actuator/**` 等静态资源默认绕过）。 |
