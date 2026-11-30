package com.presty;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PrestyApplication {

    public static void main(String[] args) {
        SpringApplication.run(PrestyApplication.class, args);
    }
}
