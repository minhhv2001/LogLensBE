package com.loglens;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.SpringApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.util.Collections;

@EntityScan("com.loglens.oracle.entity")
@EnableJpaRepositories("com.loglens.oracle.repository")
@SpringBootApplication
public class LogLensApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(LogLensApplication.class);
        application.setDefaultProperties(Collections.singletonMap(
                "spring.config.additional-location",
                "optional:file:./src/main/resources/application.properties"));
        application.run(args);
    }
}
