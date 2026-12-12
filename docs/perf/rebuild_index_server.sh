#!/bin/bash
# 用中文 Embedding 重建 Chroma 索引（一次性操作）
# 服务器挂载目录：../ai-service/data/chroma_sop -> /app/data/chroma_sop
set -e

echo "=== 备份旧索引 ==="
IDX=/home/iiip603/flash-wms-oms/backend/ai-service/data/chroma_sop
if [ -d "$IDX" ]; then
  tar czf /home/iiip603/flash-wms-oms/backend/chroma-index-backup-$(date +%Y%m%d%H%M%S).tar.gz -C "$(dirname $IDX)" "$(basename $IDX)" 2>/dev/null || true
  echo "已备份"
fi

echo "=== 清空旧索引（英文模型建立，与新模型不兼容）==="
rm -rf ${IDX:?}/*
ls -la $IDX || true

echo "=== 在容器内用中文模型重建索引 ==="
cd /home/iiip603/flash-wms-oms/backend/docker-compose
docker compose run --rm --entrypoint python flash-ai-service -c "
import os
from app.core.config import settings
from app.rag import chroma_store
from app.rag.sop_loader import load_sop_documents

docs = load_sop_documents()
print('SOP 文档:', len(docs))
print('Embedding:', settings.embedding_model or '(本地默认)')
settings.chroma_build_on_start = True
chroma_store.init_chroma(docs, settings)
print('ready =', chroma_store.is_chroma_ready())

# 分离度自检
pos = [('商品显示无货，钱已经付了怎么办','sop_out_of_stock'),('收到的鸡蛋全碎了，要求退货','sop_damaged_item')]
neg = ['你们的会员积分怎么兑换','我想咨询一下发票怎么开']
for q,exp in pos:
    h = dict(chroma_store.query_chroma(q, top_k=5))
    print(f'POS {q[:14]:<16} expected={h.get(exp,0):.4f} top1={max(h.values()) if h else 0:.4f}')
for q in neg:
    h = dict(chroma_store.query_chroma(q, top_k=5))
    print(f'NEG {q[:14]:<16} top1={max(h.values()) if h else 0:.4f}')
" 2>&1 | grep -vE "^\s*$"
