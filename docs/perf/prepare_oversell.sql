-- 超卖正确性压测：准备数据（warehouseId=1, SKU001）
-- 目标：可用库存固定为 100，供 200 并发各预占 1 件 → 期望成功约 100、失败约 100

USE flash_wms_oms;

-- 1) 清理该 SKU 上一次压测残留预占（按需；生产库勿直接跑）
DELETE FROM wms_inventory_reserve
WHERE warehouse_id = 1 AND sku_code = 'SKU001'
  AND order_no LIKE 'PT%';

DELETE FROM wms_inventory_flow
WHERE warehouse_id = 1 AND sku_code = 'SKU001'
  AND biz_no LIKE 'PT%';

-- 2) 重置三账：physical=100, available=100, locked=0
UPDATE wms_inventory
SET physical_qty  = 100,
    locked_qty    = 0,
    available_qty = 100,
    version       = version + 1,
    update_time   = NOW()
WHERE warehouse_id = 1 AND sku_code = 'SKU001';

-- 3) 核对
SELECT warehouse_id, sku_code, physical_qty, locked_qty, available_qty, version
FROM wms_inventory
WHERE warehouse_id = 1 AND sku_code = 'SKU001';
