#!/usr/bin/env bash
# 一键部署：中间件 + 业务

set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
if [[ -f "${ROOT}/docker-compose.yml" ]]; then
  COMPOSE_DIR="${ROOT}"
elif [[ -f "${ROOT}/docker-compose/docker-compose.yml" ]]; then
  COMPOSE_DIR="${ROOT}/docker-compose"
else
  echo "[ERROR] 找不到 docker-compose.yml"
  exit 1
fi

BACKEND_DIR="$(cd "${COMPOSE_DIR}/.." && pwd)"
cd "${COMPOSE_DIR}"

echo "[$(date '+%F %T')] 检查配置与产物..."
[[ -f .env && -f common.env ]] || { echo "[ERROR] 缺少 .env 或 common.env"; exit 1; }
for j in flash-auth-server.jar flash-oms.jar flash-wms.jar flash-admin.jar flash-gateway.jar; do
  [[ -f "${BACKEND_DIR}/jar/${j}" ]] || { echo "[ERROR] 缺少 jar: ${BACKEND_DIR}/jar/${j}"; exit 1; }
done
[[ -f "${BACKEND_DIR}/docker/Dockerfile" ]] || { echo "[ERROR] 缺少 Java Dockerfile"; exit 1; }

# Java 基础镜像标签
if ! docker image inspect eclipse-temurin:17-jre-jammy >/dev/null 2>&1; then
  if docker image inspect eclipse-temurin:17-jre >/dev/null 2>&1; then
    echo "[$(date '+%F %T')] 使用本机 eclipse-temurin:17-jre 打标签 17-jre-jammy"
    docker tag eclipse-temurin:17-jre eclipse-temurin:17-jre-jammy
  else
    echo "[ERROR] 本机没有 eclipse-temurin:17-jre，请离线导入"
    exit 1
  fi
fi

if ! docker image inspect flash-service:1.0 >/dev/null 2>&1; then
  echo "[$(date '+%F %T')] 构建 Java 运行镜像 flash-service:1.0 ..."
  docker compose build flash-gateway
else
  echo "[$(date '+%F %T')] 已存在 flash-service:1.0，跳过 Java 镜像构建"
fi

START_AI=0
if docker image inspect flash-ai-service:1.0 >/dev/null 2>&1; then
  echo "[$(date '+%F %T')] 已存在 flash-ai-service:1.0（离线镜像），跳过 AI 构建"
  START_AI=1
elif [[ ! -f "${BACKEND_DIR}/ai-service/main.py" ]]; then
  echo "[WARN] 缺少 AI 源码且无现成镜像，跳过 flash-ai-service"
elif ! docker image inspect python:3.11-slim >/dev/null 2>&1; then
  echo "[WARN] 无 flash-ai-service:1.0，也无 python:3.11-slim，跳过 AI"
  echo "       请 docker load 导入 flash-ai-service:1.0 后重新 ./deploy.sh"
else
  echo "[$(date '+%F %T')] 未找到 flash-ai-service:1.0，尝试本地构建..."
  if docker compose build flash-ai-service; then
    START_AI=1
  else
    echo "[WARN] AI 构建失败（本机通常无法访问 PyPI）。请在可联网机器构建后："
    echo "       docker save flash-ai-service:1.0 -o flash-ai-service-1.0.tar"
    echo "       docker load -i flash-ai-service-1.0.tar && ./deploy.sh"
  fi
fi

echo "[$(date '+%F %T')] 启动服务..."
if [[ "${START_AI}" -eq 1 ]]; then
  docker compose up -d
else
  docker compose up -d \
    flash-mysql flash-redis flash-rabbitmq flash-nacos \
    flash-auth-server flash-oms flash-wms flash-admin flash-gateway
fi

echo "[$(date '+%F %T')] 当前状态："
docker compose ps
echo "完成。Gateway: http://<服务器IP>:18080"
[[ "${START_AI}" -eq 1 ]] && echo "AI: http://<服务器IP>:8000"
