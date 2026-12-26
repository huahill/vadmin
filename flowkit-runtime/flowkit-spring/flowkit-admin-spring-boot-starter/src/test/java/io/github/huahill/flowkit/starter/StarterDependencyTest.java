package io.github.huahill.flowkit.starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class StarterDependencyTest {
    @Test
    void composesTheRuntimeAndAdminAdaptersWithoutRedisJdbcOrExamples() throws Exception {
        var pom = Path.of("pom.xml");
        assertThat(Files.exists(pom)).isTrue();

        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(pom.toFile());
        var dependencies = document.getElementsByTagName("dependency");
        var coordinates = new HashMap<String, Element>();
        for (var index = 0; index < dependencies.getLength(); index++) {
            var dependency = (Element) dependencies.item(index);
            coordinates.put(text(dependency, "artifactId"), dependency);
        }

        assertThat(coordinates).containsKeys(
                "flowkit-runtime-spring-boot-starter",
                "flowkit-admin",
                "flowkit-spring-security",
                "flowkit-spring-jpa",
                "flowkit-spring-boot",
                "flowkit-spring-flow",
                "spring-boot-starter",
                "vaadin-dev",
                "postgresql");
        assertThat(text(coordinates.get("vaadin-dev"), "optional")).isEqualTo("true");
        assertThat(text(coordinates.get("postgresql"), "scope")).isEqualTo("runtime");
        assertThat(coordinates).doesNotContainKeys(
                "flowkit-reference-app",
                "admin-example-orders",
                "flowkit-spring-jdbc",
                "flowkit-spring-failover-redis",
                "flowkit-failover-redis-spring-boot-starter",
                "spring-boot-starter-data-redis");
    }

    @Test
    void adminStarterClasspathExcludesRedisAndFailoverClasses() {
        assertPresent("io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter");
        assertPresent("io.github.huahill.flowkit.views.DefaultMainLayout");

        assertAbsent("io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter");
        assertAbsent("org.springframework.data.redis.connection.RedisConnectionFactory");
        assertAbsent("io.lettuce.core.RedisClient");
        assertAbsent("redis.clients.jedis.Jedis");
    }

    private static void assertPresent(String className) {
        assertThat(isPresent(className)).as("Expected %s on classpath", className).isTrue();
    }

    private static void assertAbsent(String className) {
        assertThat(isPresent(className))
                .as("flowkit-admin-spring-boot-starter must not pull %s onto the classpath", className)
                .isFalse();
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, StarterDependencyTest.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | NoClassDefFoundError absent) {
            return false;
        }
    }

    private static String text(Element parent, String tagName) {
        var elements = parent.getElementsByTagName(tagName);
        return elements.getLength() == 0 ? "" : elements.item(0).getTextContent().strip();
    }
}
