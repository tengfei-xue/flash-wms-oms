package com.flash.gateway;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.flash.auth.client.config.InternalRpcAutoConfiguration;
import com.flash.auth.client.config.JwtAutoConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 响应式 API 网关启动入口：统一路由转发 + 全局安全防线
 */
@SpringBootApplication(exclude = {
        JwtAutoConfiguration.class,
        InternalRpcAutoConfiguration.class,
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        MybatisPlusAutoConfiguration.class
})
@EnableDiscoveryClient
public class FlashGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashGatewayApplication.class, args);
    }
}
