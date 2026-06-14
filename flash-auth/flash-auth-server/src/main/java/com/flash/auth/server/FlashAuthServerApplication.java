package com.flash.auth.server;

import com.flash.auth.client.properties.SecurityProperties;
import com.flash.auth.server.config.AuthProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 认证中心独立微服务启动入口
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@SpringBootApplication(scanBasePackages = "com.flash.auth.server",exclude = {UserDetailsServiceAutoConfiguration.class})
@MapperScan("com.flash.auth.server.mapper")
@EnableConfigurationProperties({AuthProperties.class, SecurityProperties.class})
@EnableDiscoveryClient
public class FlashAuthServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashAuthServerApplication.class, args);
    }
}
