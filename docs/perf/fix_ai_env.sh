#!/bin/bash
# 为 AI 服务补充 Embedding 配置，避免回退到需下载 79MB ONNX 的本地模型
set -e
cd /home/iiip603/flash-wms-oms/backend/docker-compose || exit 1

cp .env .env.bak.$(date +%Y%m%d%H%M%S)
cp docker-compose.yml docker-compose.yml.bak.$(date +%Y%m%d%H%M%S)

# 1) .env 追加 Embedding 配置（复用 OPENAI_API_KEY 的值）
if ! grep -q "^EMBEDDING_API_KEY=" .env; then
  OPENAI_KEY=$(grep "^OPENAI_API_KEY=" .env | cut -d'=' -f2-)
  cat >> .env <<EOF

# ---- Embedding（中文向量模型，避免回退到需下载 79MB 的本地 ONNX）----
EMBEDDING_API_KEY=${OPENAI_KEY}
EMBEDDING_API_BASE=https://api.siliconflow.cn/v1
EMBEDDING_MODEL=Qwen/Qwen3-Embedding-0.6B
EOF
  echo "OK: .env 已追加 EMBEDDING 配置"
else
  echo "SKIP: .env 已有 EMBEDDING_API_KEY"
fi

# 2) compose 的 ai 服务 environment 补 EMBEDDING 与 MAX_TOKENS
python3 <<'PYEOF'
p = 'docker-compose.yml'
s = open(p).read()

old = """      OPENAI_API_KEY: ${OPENAI_API_KEY:-}
      REDIS_URL: redis://:${FLASH_REDIS_PASSWORD}@flash-redis:6379/8"""
new = """      OPENAI_API_KEY: ${OPENAI_API_KEY:-}
      LLM_MAX_TOKENS: ${LLM_MAX_TOKENS:-6000}
      EMBEDDING_API_KEY: ${EMBEDDING_API_KEY:-}
      EMBEDDING_API_BASE: ${EMBEDDING_API_BASE:-https://api.siliconflow.cn/v1}
      EMBEDDING_MODEL: ${EMBEDDING_MODEL:-Qwen/Qwen3-Embedding-0.6B}
      REDIS_URL: redis://:${FLASH_REDIS_PASSWORD}@flash-redis:6379/8"""
if old not in s:
    raise SystemExit("ERROR: OPENAI_API_KEY 段未匹配")
s = s.replace(old, new, 1)

# CHROMA_BUILD_ON_START 改为 false（避免每次启动重建索引；
# 首次建好后应设 false，需要重建时手动改 true 或用脚本）
s = s.replace('CHROMA_BUILD_ON_START: "true"', 'CHROMA_BUILD_ON_START: "false"', 1)

open(p, 'w').write(s)
print("OK: compose 已注入 EMBEDDING 环境变量，CHROMA_BUILD_ON_START 改为 false")
PYEOF

echo "=== 校验 ==="
sed -n '/^  flash-ai-service:/,/^  flash-/p' docker-compose.yml | grep -E "EMBEDDING|CHROMA_BUILD|LLM_MAX|OPENAI_MODEL"
