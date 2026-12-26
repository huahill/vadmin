# FlowKit - Redis 围栏会话故障接管

[English](../en/session-failover.md) | 简体中文

`flowkit-failover-redis-spring-boot-starter` 是独立可选的附加 Starter，为
Kubernetes 多副本无粘性会话下的 Vaadin Flow 应用提供高可用会话故障接管。
它同时适用于纯 Vaadin 业务前台、FlowKit 管理后台以及前后台共存部署，且**零
Admin 壳层、零 Spring Security、零 JPA 依赖**。

## 为什么采用 Lua 原子围栏而非默认 Spring Session

标准的 `Spring Session Data Redis` 没有“校验租约持有者 + 写回快照”的原子 Lua
钩子；其默认 `ON_SET_ATTRIBUTE` 模式会漏写 Vaadin 对 `VaadinSession` / UI
树的原地修改，而 `SaveMode.ALWAYS` 在并发请求下会造成状态互相覆盖。

FlowKit 通过 `FencedRedisSessionRepository` 与 `FlowSessionFailoverFilter`
解决这些问题：

- **Lua 原子围栏写回**：读前获取会话独占租约、慢请求由后台自动续租、保存
  （`SAVE_AND_RELEASE`）与删除（`DELETE_AND_RELEASE`）均在单次 Lua 脚本内校验
  租约持有者。节点 GC 停顿或失联后绝不会覆盖接管节点的新快照。
- **跨版本信封安全降级**：`SessionEnvelope` 在反序列化之前校验 `version`
  标识，滚动升级遇到不兼容版本时安全降级重建，不抛反序列化异常。
- **静态资源绕过锁**：`/VAADIN/**`、`/*/VAADIN/**`、` /aura/**`、`/actuator/**`、
  图标及自定义 `bypass-paths` 均不争抢会话锁。
- **故障显式返回 `503`**：租约超时或 Redis 不可用时直接返回 HTTP `503`
  （`Cache-Control: no-store`），绝不重定向至 `/admin/login`。

## Maven 依赖

通过 `flowkit-bom` 对齐版本，在 `flowkit-runtime-spring-boot-starter` 或
`flowkit-admin-spring-boot-starter` 之外按需添加：

```xml
<dependency>
    <groupId>io.github.huahill</groupId>
    <artifactId>flowkit-failover-redis-spring-boot-starter</artifactId>
</dependency>
```

Redis 连接直接复用 Spring Boot 标准 `spring.data.redis.*` 配置（支持单机、哨兵、
集群、SSL 与连接池）。默认 `flowkit.session-failover.enabled=false` 时完全静默，
不连接 Redis。

## 部署模式（`SessionScopeMatcher`）

| 模式 | 适用场景 | 默认 Cookie 与隔离方式 |
| --- | --- | --- |
| `all` | 单一入口 Vaadin Flow 应用（纯前台或纯后台） | `FLOWKIT_SID`（`fk.*`），与容器原生 `JSESSIONID` 彻底隔离 |
| `frontend-only` | 仅前台路由走 Redis 接管，后台/原生会话透传 | `FLOWKIT_FRONT_SID`（`fkf.*`），免疫同域外来 `JSESSIONID` |
| `admin-only` | 仅管理后台走 Redis 接管，其他路径透传 | `FLOWKIT_ADMIN_SID`（`fka.*`） |
| `coexist` | 同一进程、同一浏览器内同时运行管理后台与业务前台 | 双 Cookie（`FLOWKIT_ADMIN_SID` / `FLOWKIT_FRONT_SID`）、双前缀（`fka.` / `fkf.`）、双 Redis 命名空间（`admin:` / `frontend:`） |

`SessionScopeMatchers` 内置的关键线上防护：

- **免疫同域外来 `JSESSIONID`**：专用 Cookie 默认 `passthrough-foreign-sessions=false`，
  同域名其他 Java 服务种下的 `JSESSIONID` 或非法旧 Cookie 不会把故障接管路由拖回节点本地内存。
- **识别 Vaadin 25 初始化请求**：自动解析 `GET /admin/?v-r=init&location=...` 中的
  `location` 逻辑路由，确保共用 Vaadin servlet 根路径下的前台路由不被宽泛的后台规则误抢。
- **网关前缀感知与 `no-referrer` 消歧**：解析 `Referer` 时自动剥离
  `flowkit.web.public-path-prefix`，并通过 `prefer-frontend-on-no-referer-callback`
  支持设置了 `referrerpolicy="no-referrer"` 的嵌入式 iframe 回调消歧。

## 配置示例（`coexist` 或 `frontend-only`）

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
    # 默认值为 auto：自动从 META-INF/build-info.properties（Spring Boot 4 的 SNAPSHOT
    # 构建建议配置 <time>${maven.build.timestamp}</time>）和/或 git.properties 派生
    # 同构建多副本一致的版本指纹，缺失时回退为 v1；如需手动控制，可显式指定固定值（如 v1/v2）。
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

## 视图可序列化与敏感态安全清单

FlowKit 内置的管理外壳与系统视图（`DefaultMainLayout`、`UsersView`、`RolesView`、
`PermissionsView`、`AuditView`、`ExternalGrantsView`、`DefaultHomeView`、`LoginView`）
均已完成可序列化改造，并通过 `FlowBeanResolver` 在接管节点重解析服务。

业务视图接入多副本故障接管时应遵守：

1. Spring 服务引用与大体积瞬态读快照必须标记为 `transient`，通过 `FlowBeanResolver` 懒重解析；
2. 二级弹窗、抽屉与行动作在接管反序列化后若发现 `transient` 快照为空，须按需单条重载；
3. **严禁将明文凭据写入 Vaadin 组件 `StateNode`**（如密码、Bearer/Access Token、API Key），
   避免明文随组件树进入 Redis；
4. 若不希望 Redis 瞬时抖动触发 K8s readiness 摘流，保持 `management.health.redis.enabled=false`，
   由故障接管过滤器按需返回明确 `503`；
5. 持有 `Grid` 或 `Grid.Column` 字段的视图，不要向 `Grid.addColumn(ValueProvider)` 传入捕获 `this`
   的 Lambda 或方法引用（Vaadin `Grid` 内部会再套一层 `SerializedLambda`，可能触发 JDK 循环反序列化
   `ClassCastException`），应改用显式非 Lambda `ValueProvider` 实现，并在单测中从挂载 `UI`、`Grid`
   与各 `Grid.Column` 多入口校验反序列化。
