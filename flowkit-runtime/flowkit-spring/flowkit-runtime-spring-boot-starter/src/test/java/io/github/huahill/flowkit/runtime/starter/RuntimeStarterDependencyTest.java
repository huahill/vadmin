package io.github.huahill.flowkit.runtime.starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class RuntimeStarterDependencyTest {

    @Test
    void composesOnlyLightweightFlowRuntimeWithoutAdminSecurityJpaOrRedis() throws Exception {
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
                "flowkit-spring-runtime", "spring-boot-starter-webmvc", "vaadin-core", "vaadin-spring", "vaadin-dev");
        assertThat(text(coordinates.get("vaadin-dev"), "optional")).isEqualTo("true");
        assertThat(coordinates).doesNotContainKeys(
                "flowkit-admin",
                "flowkit-spring-security",
                "flowkit-spring-jpa",
                "flowkit-spring-jdbc",
                "flowkit-spring-failover-redis",
                "spring-boot-starter-security",
                "spring-boot-starter-data-jpa",
                "spring-boot-starter-data-redis",
                "postgresql");
    }

    @Test
    void runtimeClasspathExcludesAdminSecurityJpaAndRedisClasses() {
        assertAbsent("io.github.huahill.flowkit.views.DefaultMainLayout");
        assertAbsent("io.github.huahill.flowkit.springsecurity.SpringSecurityConfiguration");
        assertAbsent("org.springframework.security.config.annotation.web.builders.HttpSecurity");
        assertAbsent("jakarta.persistence.EntityManager");
        assertAbsent("org.hibernate.SessionFactory");
        assertAbsent("org.flywaydb.core.Flyway");
        assertAbsent("org.springframework.data.redis.connection.RedisConnectionFactory");
        assertAbsent("io.lettuce.core.RedisClient");
        assertAbsent("io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter");
    }

    private static void assertAbsent(String className) {
        assertThat(isPresent(className))
                .as("flowkit-runtime-spring-boot-starter must not pull %s onto the classpath", className)
                .isFalse();
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, RuntimeStarterDependencyTest.class.getClassLoader());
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
