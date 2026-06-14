package com.flash.oms;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(scanBasePackages = {"com.flash.oms", "com.flash.common"},exclude = {UserDetailsServiceAutoConfiguration.class})
@MapperScan("com.flash.oms.mapper")
@EnableFeignClients(basePackages = "com.flash.common.api.client")
@EnableDiscoveryClient
public class FlashOmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashOmsApplication.class, args);
    }
}
