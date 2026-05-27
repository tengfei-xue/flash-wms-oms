package com.flash.wms.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Redis Lua 脚本注册
 */
@Configuration
public class RedisScriptConfig {

  @Bean
  public RedisScript<Long> stockReserveBatchScript() {
    DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    script.setLocation(new ClassPathResource("lua/stock_reserve_batch.lua"));
    script.setResultType(Long.class);
    return script;
  }

  @Bean
  public RedisScript<Long> stockReleaseBatchScript() {
    DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    script.setLocation(new ClassPathResource("lua/stock_release_batch.lua"));
    script.setResultType(Long.class);
    return script;
  }
}
