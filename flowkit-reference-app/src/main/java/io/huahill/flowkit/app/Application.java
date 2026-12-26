package io.huahill.flowkit.app;

import com.vaadin.flow.spring.annotation.EnableVaadin;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

@SpringBootApplication(scanBasePackages = "io.huahill.flowkit")
@EnableVaadin({
        "io.huahill.flowkit.app",
        "io.huahill.flowkit"
})
@EntityScan(basePackages = "io.huahill.flowkit.springjpa")
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
