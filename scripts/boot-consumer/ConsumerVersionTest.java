package io.github.huahill.flowkit.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.huahill.flowkit.flow.navigation.AdminHostLayout;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootVersion;

class ConsumerVersionTest {
    @Test
    void usesTheRequestedBootAndTheStagedFlowKitJar() throws Exception {
        assertThat(SpringBootVersion.getVersion()).isEqualTo(System.getProperty("consumer.boot.version"));

        var source = AdminHostLayout.class.getProtectionDomain().getCodeSource();
        var jar = Path.of(source.getLocation().toURI());
        assertThat(jar).isRegularFile();
        assertThat(jar.toRealPath().startsWith(Path.of(System.getProperty("maven.repo.local")).toRealPath()))
                .as("FlowKit must come from the staged repository: %s", jar).isTrue();
    }
}
