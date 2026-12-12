#!/bin/bash
# 检查并修复 AI 服务的 Embedding 配置
cd /home/iiip603/flash-wms-oms/backend/docker-compose || exit 1

echo "=== 当前 .env 中 AI 相关配置 ==="
grep -E '^(OPENAI|EMBEDDING|ALERT)[A-Z0-9_]*=' .env 2>/dev/null | cut -d= -f1

echo ""
echo "=== compose 中 ai 服务是否有 EMBEDDING 环境变量 ==="
grep -c "EMBEDDING" docker-compose.yml || echo "0 (未配置)"
