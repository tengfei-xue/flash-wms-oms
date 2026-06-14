package com.flash.wms;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@EnableFeignClients(basePackages = "com.flash.common.api.client")
@SpringBootApplication(scanBasePackages = {"com.flash.wms", "com.flash.common"},exclude = {UserDetailsServiceAutoConfiguration.class})
@MapperScan("com.flash.wms.mapper")
@EnableDiscoveryClient
public class FlashWmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashWmsApplication.class, args);
    }
}
