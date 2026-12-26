package io.huahill.flowkit.contracts.build;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

class ReactorCoordinateTest {

    @Test
    void usesOnlyFlowKitReactorCoordinates() throws Exception {
        List<Path> pomFiles = reactorPoms();
        List<String> artifactIds = pomFiles.stream().map(ReactorCoordinateTest::artifactId).toList();
        String allPomContent = pomFiles.stream().map(this::read).reduce("", String::concat);

        assertThat(artifactIds).containsExactly(
                "flowkit-parent",
                "flowkit-core", "flowkit-contracts", "flowkit-iam", "flowkit-flow",
                "flowkit-integrations", "flowkit-failover-redis",
                "flowkit-runtime", "flowkit-spring",
                "flowkit-spring-runtime", "flowkit-runtime-spring-boot-starter",
                "flowkit-spring-failover-redis", "flowkit-failover-redis-spring-boot-starter",
                "flowkit-spring-security", "flowkit-spring-jdbc", "flowkit-spring-jpa",
                "flowkit-spring-boot", "flowkit-spring-flow", "flowkit-admin",
                "flowkit-admin-spring-boot-starter", "flowkit-bom", "flowkit-reference-app");
        assertThat(allPomContent)
                .doesNotContain("io.github.huahill.flowkit", "io.huahill.flowkit", "<artifactId>admin-", "<artifactId>vadmin");
        assertThat(pomFiles.stream().map(ReactorCoordinateTest::modelVersion)).containsOnly("4.1.0");
        assertThat(pomFiles.stream().skip(1)).allSatisfy(ReactorCoordinateTest::assertInferredParent);
        assertThat(pomFiles.stream().skip(1).map(ReactorCoordinateTest::parentGroupId))
                .containsOnly("io.github.huahill");
        assertThat(pomFiles.stream().map(ReactorCoordinateTest::name))
                .allMatch(moduleName -> !moduleName.isBlank());
    }

    private static List<Path> reactorPoms() throws Exception {
        Path root = Path.of("../..").toAbsolutePath().normalize();
        List<Path> pomFiles = new ArrayList<>();
        collectReactorPoms(root.resolve("pom.xml"), pomFiles);
        return pomFiles;
    }

    private static void collectReactorPoms(Path pom, List<Path> pomFiles) throws Exception {
        pomFiles.add(pom);
        for (String child : subprojects(pom)) {
            collectReactorPoms(pom.getParent().resolve(child).resolve("pom.xml"), pomFiles);
        }
    }

    private static List<String> subprojects(Path pom) throws Exception {
        Element project = document(pom).getDocumentElement();
        return directChildren(directChildren(project, "subprojects").stream().findFirst().orElse(null), "subproject")
                .stream()
                .map(Element::getTextContent)
                .map(String::strip)
                .toList();
    }

    private static String artifactId(Path pom) {
        try {
            return directText(document(pom).getDocumentElement(), "artifactId");
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read " + pom, exception);
        }
    }

    private static void assertInferredParent(Path pom) {
        try {
            Element parent = directChildren(document(pom).getDocumentElement(), "parent").getFirst();
            assertThat(directChildren(parent, "groupId")).isEmpty();
            assertThat(directChildren(parent, "artifactId")).isEmpty();
            assertThat(directChildren(parent, "version")).isEmpty();
        } catch (RuntimeException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read " + pom, exception);
        }
    }

    private static String parentGroupId(Path pom) {
        try {
            return effectiveGroupId(resolveParentPom(pom));
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read " + pom, exception);
        }
    }

    private static String modelVersion(Path pom) {
        try {
            return directText(document(pom).getDocumentElement(), "modelVersion");
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read " + pom, exception);
        }
    }

    private static Path resolveParentPom(Path pom) throws Exception {
        Element parent = directChildren(document(pom).getDocumentElement(), "parent").getFirst();
        String relative = directChildren(parent, "relativePath").isEmpty()
                ? "../pom.xml"
                : directText(parent, "relativePath");
        Path resolved = pom.getParent().resolve(relative).normalize();
        return Files.isDirectory(resolved) ? resolved.resolve("pom.xml") : resolved;
    }

    private static String effectiveGroupId(Path pom) throws Exception {
        Element project = document(pom).getDocumentElement();
        if (!directChildren(project, "groupId").isEmpty()) {
            return directText(project, "groupId");
        }
        return effectiveGroupId(resolveParentPom(pom));
    }

    private static String name(Path pom) {
        try {
            return directText(document(pom).getDocumentElement(), "name");
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read name from " + pom, exception);
        }
    }

    private String read(Path path) {
        try {
            return Files.readString(path);
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot read " + path, exception);
        }
    }

    private static org.w3c.dom.Document document(Path pom) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(pom.toFile());
    }

    private static String directText(Element parent, String name) {
        return directChildren(parent, name).getFirst().getTextContent().strip();
    }

    private static List<Element> directChildren(Element parent, String name) {
        if (parent == null) {
            return List.of();
        }
        NodeList children = parent.getChildNodes();
        List<Element> matches = new ArrayList<>();
        for (int index = 0; index < children.getLength(); index++) {
            Node child = children.item(index);
            if (child instanceof Element element && name.equals(element.getLocalName())) {
                matches.add(element);
            }
        }
        return matches;
    }
}
