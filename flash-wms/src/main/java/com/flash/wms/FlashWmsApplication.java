package com.flash.wms;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(scanBasePackages = {"com.flash.wms", "com.flash.common"})
@MapperScan("com.flash.wms.mapper")
public class FlashWmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashWmsApplication.class, args);
    }
}
