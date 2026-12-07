#!/bin/bash
# 为 flash-wms 注入 JVM 堆参数与 Redis 连接池扩容配置
set -e
cd /home/iiip603/flash-wms-oms/backend/docker-compose

cp docker-compose.yml docker-compose.yml.bak.$(date +%Y%m%d%H%M%S)

python3 << 'PYEOF'
p = 'docker-compose.yml'
s = open(p).read()

old_block = (
    "  flash-wms:\n"
    "    <<: *flash-java\n"
    "    container_name: flash-wms\n"
    "    depends_on:\n"
)
new_block = (
    "  flash-wms:\n"
    "    <<: *flash-java\n"
    "    container_name: flash-wms\n"
    "    environment:\n"
    "      # 压测发现原 512M 堆在高并发下频繁 GC，导致乐观锁重试耗尽返回 500\n"
    "      JAVA_OPTS: \"-Xms2g -Xmx2g -XX:+UseG1GC -XX:MaxGCPauseMillis=200\"\n"
    "      # Lettuce 连接池：原配置 max-active=16，并发 1000 时严重排队\n"
    "      SPRING_DATA_REDIS_LETTUCE_POOL_MAX_ACTIVE: \"128\"\n"
    "      SPRING_DATA_REDIS_LETTUCE_POOL_MAX_IDLE: \"64\"\n"
    "      SPRING_DATA_REDIS_LETTUCE_POOL_MIN_IDLE: \"16\"\n"
    "    depends_on:\n"
)

if old_block not in s:
    raise SystemExit("ERROR: flash-wms 段未匹配")
s = s.replace(old_block, new_block, 1)
open(p, 'w').write(s)
print("OK: flash-wms 环境变量已注入")
PYEOF

echo "=== 校验 ==="
sed -n '/^  flash-wms:/,/^  flash-admin:/p' docker-compose.yml
