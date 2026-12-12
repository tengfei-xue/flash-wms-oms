#!/bin/bash
# 停容器后重建索引
set -e
cd /home/iiip603/flash-wms-oms/backend/docker-compose

echo "=== 停止 ai-service ==="
docker compose stop flash-ai-service 2>&1 | tail -2

IDX=/home/iiip603/flash-wms-oms/backend/ai-service/data/chroma_sop
echo "=== 清理旧索引 ==="
sudo -n rm -rf ${IDX:?}/* 2>/dev/null || rm -rf ${IDX:?}/* 2>/dev/null || {
  echo "普通用户删除失败，尝试用容器清理"
  docker run --rm -v "$IDX":/data alpine sh -c "rm -rf /data/*" 2>&1 | tail -2
}
echo "=== 清理后 ==="
ls -la $IDX 2>/dev/null || echo "(空)"

echo "=== 容器内重建索引（中文 Embedding）==="
docker compose run --rm --entrypoint python flash-ai-service -c "
from app.core.config import settings
from app.rag import chroma_store
from app.rag.sop_loader import load_sop_documents
docs = load_sop_documents()
print('SOP 文档:', len(docs))
print('Embedding:', settings.embedding_model or '(本地默认)')
settings.chroma_build_on_start = True
chroma_store.init_chroma(docs, settings)
print('ready =', chroma_store.is_chroma_ready())
pos = [('商品显示无货，钱已经付了怎么办','sop_out_of_stock'),('收到的鸡蛋全碎了，要求退货','sop_damaged_item')]
neg = ['你们的会员积分怎么兑换','我想咨询一下发票怎么开']
for q,exp in pos:
    h = dict(chroma_store.query_chroma(q, top_k=5))
    print(f'POS  expected={h.get(exp,0):.4f} top1={max(h.values()) if h else 0:.4f}  {q[:12]}')
for q in neg:
    h = dict(chroma_store.query_chroma(q, top_k=5))
    print(f'NEG  top1={max(h.values()) if h else 0:.4f}  {q[:12]}')
" 2>&1 | grep -vE "onnx|^\s*$" | tail -12
