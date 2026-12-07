#!/bin/bash
# 读取 Nacos 中的 datasource 配置，检查 Redis 连接池参数
TENANT="9d83e58d-4e93-406c-9c9e-0c99930f7da8"
URL="http://127.0.0.1:8848/nacos/v1/cs/configs?dataId=datasource.yaml&group=DEFAULT_GROUP&tenant=${TENANT}"
echo "=== datasource.yaml ==="
docker exec flash-nacos sh -c "curl -s '${URL}'" 2>/dev/null | head -50
echo ""
echo "=== WMS 容器内 JVM 参数 ==="
docker inspect flash-wms --format '{{range .Config.Env}}{{println .}}{{end}}' | grep -i "java_opts\|spring\|redis\|datasource"
