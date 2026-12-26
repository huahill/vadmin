package io.github.huahill.flowkit.failover.redis.starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class FailoverRedisStarterDependencyTest {

    @Test
    void composesFailoverAndRuntimeWithoutAdminSecurityOrJpa() throws Exception {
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
                "flowkit-spring-failover-redis",
                "flowkit-runtime-spring-boot-starter",
                "spring-boot-starter-data-redis");
        assertThat(coordinates).doesNotContainKeys(
                "flowkit-admin",
                "flowkit-admin-spring-boot-starter",
                "flowkit-spring-security",
                "flowkit-spring-jpa",
                "flowkit-spring-jdbc",
                "postgresql");
    }

    @Test
    void failoverClasspathExcludesAdminSecurityAndJpaClasses() {
        assertPresent("io.github.huahill.flowkit.failover.redis.FlowSessionFailoverFilter");
        assertPresent("io.github.huahill.flowkit.runtime.web.PublicPathPrefixFilter");
        assertPresent("org.springframework.data.redis.connection.RedisConnectionFactory");

        assertAbsent("io.github.huahill.flowkit.views.DefaultMainLayout");
        assertAbsent("io.github.huahill.flowkit.springsecurity.SpringSecurityConfiguration");
        assertAbsent("org.springframework.security.config.annotation.web.builders.HttpSecurity");
        assertAbsent("jakarta.persistence.EntityManager");
        assertAbsent("org.hibernate.SessionFactory");
        assertAbsent("org.flywaydb.core.Flyway");
    }

    private static void assertPresent(String className) {
        assertThat(isPresent(className)).as("Expected %s on classpath", className).isTrue();
    }

    private static void assertAbsent(String className) {
        assertThat(isPresent(className))
                .as("flowkit-failover-redis-spring-boot-starter must not pull %s onto the classpath", className)
                .isFalse();
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, FailoverRedisStarterDependencyTest.class.getClassLoader());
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
