package com.aero;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AeroBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(AeroBackendApplication.class, args);
    }
}
