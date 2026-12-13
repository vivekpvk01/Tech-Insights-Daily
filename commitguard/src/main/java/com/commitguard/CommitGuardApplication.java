package com.commitguard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CommitGuardApplication {

    public static void main(String[] args) {
        SpringApplication.run(CommitGuardApplication.class, args);
    }
}
