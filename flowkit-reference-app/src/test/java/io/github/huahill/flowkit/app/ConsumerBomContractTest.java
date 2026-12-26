package io.github.huahill.flowkit.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaadin.flow.server.Version;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;
import org.w3c.dom.Element;

class ConsumerBomContractTest {
    private static final String MAVEN_NS = "http://maven.apache.org/POM/4.1.0";
    private static final Pattern FLOW_PLUGIN_VERSION =
            Pattern.compile("<flow-maven-plugin.version>([^<]+)</flow-maven-plugin.version>");
    private static final Pattern HARDCODED_MAVEN_VERSION = Pattern.compile("<version>\\d");

    @Test
    void consumerBomMatchesTheParentContractAndDoesNotExportInternalLines() throws Exception {
        var repositoryRoot = Path.of("").toAbsolutePath().getParent();
        var parent = managedDependencies(repositoryRoot.resolve("pom.xml"));
        var bom = managedDependencies(repositoryRoot.resolve("flowkit-bom/pom.xml"));

        assertThat(parent).containsExactlyElementsOf(bom);
        assertThat(parent).extracting(ManagedDependency::artifactId)
                .doesNotContain(
                        "spring-boot-dependencies",
                        "testcontainers-bom",
                        "flyway-core",
                        "flyway-database-postgresql");
        assertThat(bom).extracting(ManagedDependency::artifactId)
                .contains(
                        "vaadin-bom",
                        "flowkit-runtime-spring-boot-starter",
                        "flowkit-admin-spring-boot-starter",
                        "flowkit-failover-redis-spring-boot-starter")
                .doesNotContain("flowkit-bom", "flowkit-reference-app");
    }

    @Test
    void adoptionGuidesImportTheBomInsteadOfAConsumerVaadinVersion() throws Exception {
        var repositoryRoot = Path.of("").toAbsolutePath().getParent();
        for (var guide : List.of("docs/en/user/getting-started.md", "docs/zh-CN/user/getting-started.md")) {
            var content = Files.readString(repositoryRoot.resolve(guide));
            assertThat(content)
                    .as(guide)
                    .contains("flowkit-bom")
                    .contains("<artifactId>vaadin-dev</artifactId>")
                    .doesNotContain("${vaadin.version}")
                    .doesNotContain("<artifactId>vaadin-bom</artifactId>");
        }
        for (var guide : List.of("docs/en/user/deployment.md", "docs/zh-CN/user/deployment.md")) {
            var content = Files.readString(repositoryRoot.resolve(guide));
            assertThat(content)
                    .as(guide)
                    .contains("<artifactId>flow-maven-plugin</artifactId>")
                    .contains("<version>${flow.version}</version>")
                    .contains("com.vaadin:flow-server")
                    .contains("dependency:tree")
                    .contains("<artifactId>flow-server-production-mode</artifactId>")
                    .doesNotContain("${vaadin.version}")
                    .doesNotContainPattern(HARDCODED_MAVEN_VERSION);
        }
        for (var guide : List.of(
                "docs/en/dev/release-guide.md",
                "docs/zh-CN/dev/release-guide.md",
                "docs/dev/contributing.md")) {
            var content = Files.readString(repositoryRoot.resolve(guide));
            assertThat(content)
                    .as(guide)
                    .doesNotContain("Use the Vaadin version from the table above")
                    .doesNotContain("版本仍使用上表中的 Vaadin 版本");
        }
        assertThat(Files.readString(repositoryRoot.resolve("docs/dev/contributing.md")))
                .contains("Spring Boot 4.x")
                .contains("Vaadin Flow 25.x")
                .doesNotContain("Spring Boot 4.1.1、Vaadin Flow 25.3.1");
    }

    @Test
    void bothAdoptionGuidesListTheBootConsumerMatrix() throws Exception {
        var root = Path.of("").toAbsolutePath().getParent();
        var workflow = new YamlPropertiesFactoryBean();
        workflow.setResources(new FileSystemResource(root.resolve(".github/workflows/verify.yml")));
        var properties = workflow.getObject();
        var versions = properties.stringPropertyNames().stream()
                .filter(key -> key.startsWith("jobs.boot-consumer.strategy.matrix.boot["))
                .map(properties::getProperty)
                .toList();
        assertThat(versions).isNotEmpty().doesNotHaveDuplicates();
        for (var language : List.of("en", "zh-CN")) {
            var guide = root.resolve("docs/" + language + "/user/getting-started.md");
            var documented = Pattern.compile("(?m)^\\| `(4\\.\\d+\\.\\d+)` \\|")
                    .matcher(Files.readString(guide)).results().map(row -> row.group(1)).toList();
            assertThat(documented).as(guide.toString()).containsExactlyInAnyOrderElementsOf(versions);
        }
    }

    @Test
    void flowMavenPluginMatchesTheFlowServerManagedByTheBom() throws Exception {
        var repositoryRoot = Path.of("").toAbsolutePath().getParent();
        assertThat(property(repositoryRoot.resolve("pom.xml"), FLOW_PLUGIN_VERSION))
                .isEqualTo(Version.getFullVersion());
    }

    private static String property(Path pom, Pattern pattern) throws Exception {
        var matcher = pattern.matcher(Files.readString(pom));
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private static List<ManagedDependency> managedDependencies(Path pom) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(pom.toFile());
        var management = (Element) document.getElementsByTagNameNS(MAVEN_NS, "dependencyManagement").item(0);
        var dependencies = firstChild(management, "dependencies");
        var result = new ArrayList<ManagedDependency>();
        var child = dependencies.getFirstChild();
        while (child != null) {
            if (child instanceof Element element && "dependency".equals(element.getLocalName())) {
                result.add(new ManagedDependency(
                        text(element, "groupId"),
                        text(element, "artifactId"),
                        text(element, "version"),
                        text(element, "type"),
                        text(element, "scope")));
            }
            child = child.getNextSibling();
        }
        return result;
    }

    private static Element firstChild(Element parent, String name) {
        var child = parent.getFirstChild();
        while (child != null) {
            if (child instanceof Element element && name.equals(element.getLocalName())) {
                return element;
            }
            child = child.getNextSibling();
        }
        throw new IllegalStateException("Missing " + name);
    }

    private static String text(Element dependency, String name) {
        var child = dependency.getFirstChild();
        while (child != null) {
            if (child instanceof Element element && name.equals(element.getLocalName())) {
                return element.getTextContent().trim();
            }
            child = child.getNextSibling();
        }
        return "";
    }


    private record ManagedDependency(
            String groupId, String artifactId, String version, String type, String scope) {
    }
}
