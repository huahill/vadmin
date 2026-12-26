package io.github.huahill.flowkit.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CurrentDocumentationTest {
    private static final List<String> CURRENT_GUIDES = List.of(
            "README.md",
            "README.zh-CN.md",
            "docs/requirements.md",
            "docs/contributing.md",
            "docs/en/getting-started.md",
            "docs/en/runtime.md",
            "docs/en/session-failover.md",
            "docs/en/modules.md",
            "docs/en/configuration.md",
            "docs/en/appearance.md",
            "docs/en/security.md",
            "docs/en/deployment.md",
            "docs/en/architecture.md",
            "docs/en/release-guide.md",
            "docs/en/theme-tokens.md",
            "docs/zh-CN/getting-started.md",
            "docs/zh-CN/runtime.md",
            "docs/zh-CN/session-failover.md",
            "docs/zh-CN/modules.md",
            "docs/zh-CN/configuration.md",
            "docs/zh-CN/appearance.md",
            "docs/zh-CN/security.md",
            "docs/zh-CN/deployment.md",
            "docs/zh-CN/architecture.md",
            "docs/zh-CN/release-guide.md",
            "docs/zh-CN/theme-tokens.md");

    @Test
    void currentAdoptionGuidesDescribeTheStarterInsteadOfRetiredExamplesOrARequiredCustomShell() throws IOException {
        var repositoryRoot = Path.of("").toAbsolutePath().getParent();
        for (var guide : CURRENT_GUIDES) {
            var content = Files.readString(repositoryRoot.resolve(guide));
            assertThat(content)
                    .as(guide)
                    .doesNotContain("admin-example-orders", "CustomersView", "/orders", "/customers")
                    .doesNotContain("must create `MainLayout`", "必须创建 `MainLayout`",
                            "InventoryViewProductionAnchor")
                    .doesNotContain("comfortable/compact", "舒适/紧凑", "semantic `--admin-*` tokens",
                            "语义主题 token")
                    .contains("FlowKit")
                    .doesNotContain("Vaadin Admin Starter", "vaadin-admin-starter",
                            "io.github.vaadinadminstarter", "admin-spring-starter",
                            "vadmin-spring-boot-starter", "io.github.huahill.vadmin");
        }
    }
}
