package com.loglens;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@EntityScan("com.loglens.oracle.entity")
@EnableJpaRepositories("com.loglens.oracle.repository")
@SpringBootApplication
public class LogLensApplication {

    public static void main(String[] args) {
        SpringApplication.run(LogLensApplication.class, args);
    }
}
