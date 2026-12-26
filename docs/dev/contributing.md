# 贡献指南

FlowKit publication coordinate: `io.github.huahill:flowkit-admin-spring-boot-starter`.

## 兼容性基线

提交必须在 Java 25 和项目 Maven Wrapper（Maven 4.0.0-rc-7）上构建。项目使用
Spring Boot 4.x、Vaadin Flow 25.x 和 PostgreSQL 18。构建版本以根 POM 为准，
消费端覆盖范围见[兼容性矩阵](../zh-CN/user/getting-started.md#spring-boot-兼容性)。
Maven 4 仍为 RC 版本，其 GA 升级同样需要独立变更。

Java、Maven、Spring Boot 或 Vaadin 的主版本升级必须通过独立 PR 完成，说明兼容性
影响，并通过全部 CI 验证。依赖的小版本或补丁升级也应先在完整测试矩阵中验证。

## Vaadin 升级

Dependabot 忽略 `com.vaadin:vaadin-bom` 和 `com.vaadin:flow-maven-plugin`。
`Update Vaadin` 每天检查 Maven Central，也可以在 main 上手动触发。
它只选择当前主版本内更新的稳定 BOM，从 Maven 生效 POM 中读取受管的
`com.vaadin:flow-server` 版本，确认对应插件已发布后，在同一个 PR 中更新
`vaadin.version` 和 `flow-maven-plugin.version`。`flow-build-tools` 直接由 BOM 管理。
仅发布插件时不创建 PR。插件尚未发布时，任务失败并在下次运行时重试。

在仓库根目录运行 `python3 scripts/update-vaadin.py` 可在本地更新根 POM。
运行 `python3 -B scripts/test-update-vaadin.py` 可离线验证升级策略（Python 3.11+）。
仓库须允许 GitHub Actions 创建 PR。工作流会补触发缺失的 Verify 检查，
不会批准或合并 PR。关闭某版本的升级 PR 后，定时任务不会为该版本重复开单。

## 本地验证

```bash
./mvnw -B -ntp verify
./mvnw -B -ntp -Pproduction verify
docker compose --env-file .env.example config
docker build -t flowkit:local .
```

修改核心权限、数据库迁移、安全适配器或 Flow 交互时，应增加相应的单元、集成或
浏览器测试。提交前运行 `git diff --check`，并确保架构测试仍阻止核心模块依赖 Spring
或持久化实现。

## Spring Boot 消费端矩阵

启动 Docker。在仓库根目录构建一次 FlowKit，然后让独立应用使用各自的 Boot BOM。
脚本沿用示例应用和 `ApplicationContextIT`，使用临时 Maven 仓库隔离本次构建产物。

```bash
repo="$(mktemp -d)"
bash scripts/verify-boot-consumer.sh "$repo" build
for boot in 4.0.7 4.1.2 4.2.0; do
  bash scripts/verify-boot-consumer.sh "$repo" "$boot" || exit 1
done
```

调整版本时同步更新 [Verify](../../.github/workflows/verify.yml) 的 `boot-consumer` 矩阵、
上述示例及中英文快速开始。不要给 FlowKit 的构建传入消费端 Boot 版本，否则会掩盖二进制兼容问题。

## 代码和文档约定

使用 Java 25 的标准格式与 UTF-8 源码。保持现有 package 与模块边界，避免与当前任务
无关的重排或格式化。面向用户的 UI 文案和运维文档以中文为先；安全、版本和部署变更
必须同步更新相关文档。

新增运行时、持久化、身份、文件存储、消息或外部服务适配器前，必须先记录架构决策：
它实现哪个 contracts 端口、依赖方向是什么、失败语义如何处理、如何配置和验证。没有
该决策，不应直接把第三方 SDK 引入 core 或 Flow 模块。
