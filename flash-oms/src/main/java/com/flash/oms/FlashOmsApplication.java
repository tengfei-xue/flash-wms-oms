package com.flash.oms;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"com.flash.oms", "com.flash.common"})
@MapperScan("com.flash.oms.mapper")
public class FlashOmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashOmsApplication.class, args);
    }
}
