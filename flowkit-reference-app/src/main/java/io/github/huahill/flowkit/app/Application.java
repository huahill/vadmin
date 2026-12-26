package io.github.huahill.flowkit.app;

import com.vaadin.flow.spring.annotation.EnableVaadin;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

@SpringBootApplication(scanBasePackages = "io.github.huahill.flowkit")
@EnableVaadin({
        "io.github.huahill.flowkit.app",
        "io.github.huahill.flowkit"
})
@EntityScan(basePackages = "io.github.huahill.flowkit.springjpa")
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
