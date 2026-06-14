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

  /**
   * 库存批量预留 Lua 脚本
   */
  @Bean
  public RedisScript<Long> stockReserveBatchScript() {
    DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    script.setLocation(new ClassPathResource("lua/stock_reserve_batch.lua"));
    script.setResultType(Long.class);
    return script;
  }

  /**
   * 库存批量释放 Lua 脚本
   */
  @Bean
  public RedisScript<Long> stockReleaseBatchScript() {
    DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    script.setLocation(new ClassPathResource("lua/stock_release_batch.lua"));
    script.setResultType(Long.class);
    return script;
  }

  /**
   * 库存批量补偿 Lua 脚本
   */
  @Bean
  public RedisScript<Long> stockCompensateBatchScript() {
    DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    script.setLocation(new ClassPathResource("lua/stock_compensate_batch.lua"));
    script.setResultType(Long.class);
    return script;
  }
}
