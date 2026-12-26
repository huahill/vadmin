# FlowKit - 共享 Flow 运行底座

[English](../en/runtime.md) | 简体中文

`flowkit-runtime-spring-boot-starter` 提供面向独立 Vaadin Flow 业务前台与
FlowKit 管理后台共同复用的轻量级生产运行底座，**完全不依赖**管理外壳、
Spring Security、JPA、Flyway 与 Redis。

## 适用场景

- 构建独立或嵌入外部宿主的 Vaadin Flow 业务前台，不需要管理壳层和 IAM 表；
- 应用部署在会裁剪路径前缀的反向代理或网关后（例如外网 `/rdc-ci/admin/*` 转发给后端 `/admin/*`）；
- 开启 Spring Boot AOT 构建，且存在带构造参数注入的独立 `@Route` 视图；
- 使用 `flowkit-admin-spring-boot-starter`（已传递包含该底座，无需重复引入）。

## Maven 依赖

通过 `flowkit-bom` 对齐版本后引入底座 Starter：

```xml
<dependency>
    <groupId>io.github.huahill</groupId>
    <artifactId>flowkit-runtime-spring-boot-starter</artifactId>
</dependency>
```

## 反向代理公共路径前缀改写

当网关在转发前裁剪公共路径前缀时，不能设置 `server.servlet.context-path`
（否则后端无法匹配已被裁剪的路径），但未改写的同主机重定向和根路径
`Set-Cookie` 会丢失公共前缀。

在 `application.yml` 中配置静态前缀（或可信代理请求头）：

```yaml
flowkit:
  web:
    public-path-prefix:
      path: /rdc-ci
      # 可选：信任网关动态传入的前缀请求头
      # header-name: X-Forwarded-Prefix
```

运行特性：

- **默认静默**：`path` 与 `header-name` 均为空时完全透传，不改变响应；
- **过滤器顺序**：注册于 `Ordered.HIGHEST_PRECEDENCE + 1`（在 `ForwardedHeaderFilter`
  之后、Spring Security 与会话故障接管之前），确保登录重定向与根路径 `Set-Cookie`
  在提交前统一补齐前缀；
- **容器 Cookie Path 对齐**：配置静态 `path` 时，启动期同步通过
  `ServletContextInitializer` 对齐容器原生 `SessionCookieConfig` 路径。

## Spring Boot AOT 独立 `@Route` 原型装配

在 Spring Boot AOT 生产构建下，带构造参数注入的独立 `@Route` 或 `@Layout`
如果缺少原型 Bean 定义与构造器反射提示，运行时会被 Vaadin `SpringInstantiator`
报 `NoSuchMethodException`。

使用 `@FlowRoutePrototype` 标注独立路由视图：

```java
@FlowRoutePrototype
@Route(value = "projects/:projectId/environments", autoLayout = false)
public final class ProjectEnvironmentsView extends Div {
    public ProjectEnvironmentsView(EnvironmentQueryService queryService) {
        // ...
    }
}
```

`@FlowRoutePrototype` 组合了 `@Component` 与 `@Scope("prototype")`。
`FlowRouteAotProcessor` 在构建期校验 `@Route`/`@Layout` 非单例，并自动注册
AOT 所需的公有构造器反射提示。

## 反序列化后重解析 Bean（`FlowBeanResolver`）

开启外部会话故障接管后，Vaadin 视图会在节点间序列化传输。Spring 服务与瞬态读快照必须标记为
`transient`，绝不写入 Redis。

通过 `FlowBeanResolver` 在接管节点上按需懒重解析 `transient` 服务：

```java
private transient EnvironmentQueryService queryService;

private EnvironmentQueryService queryService() {
    if (queryService == null) {
        queryService = FlowBeanResolver.resolve(EnvironmentQueryService.class);
    }
    return queryService;
}
```

完整的视图序列化与敏感态安全清单见[会话故障接管](session-failover.md)。
