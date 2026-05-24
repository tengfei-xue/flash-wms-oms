package com.flash.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"com.flash.auth", "com.flash.common"})
public class FlashAuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashAuthApplication.class, args);
    }
}
