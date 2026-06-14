package com.flash.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 后台域微服务启动入口：MDM 主数据 + SYS 用户角色管理
 */
@SpringBootApplication(scanBasePackages = {"com.flash.admin", "com.flash.common"},exclude = {UserDetailsServiceAutoConfiguration.class})
@EnableFeignClients(basePackages = "com.flash.common.api.client")
@MapperScan({"com.flash.admin.mapper.mdm", "com.flash.admin.mapper.sys"})
@EnableDiscoveryClient
public class FlashAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashAdminApplication.class, args);
    }
}
