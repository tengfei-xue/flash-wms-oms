#!/usr/bin/env bash
# 一键停止：停掉本项目全部容器（保留 middleware 数据）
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

cd "${COMPOSE_DIR}"
echo "[$(date '+%F %T')] 停止 flash-wms-oms 全部容器..."
docker compose down
docker compose ps
echo "完成。数据目录仍保留，再次启动请执行 ./deploy.sh"
