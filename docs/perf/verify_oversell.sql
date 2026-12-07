-- 超卖正确性压测：结果核对（跑完 JMeter 后执行）
USE flash_wms_oms;

-- 1) 三账：available 应约为 0，locked 应约为 100，physical 仍为 100
SELECT warehouse_id, sku_code, physical_qty, locked_qty, available_qty,
       (physical_qty = available_qty + locked_qty) AS balance_ok
FROM wms_inventory
WHERE warehouse_id = 1 AND sku_code = 'SKU001';

-- 2) 本次压测 LOCKED 预占合计（order_no 前缀 PT）
SELECT COUNT(*) AS locked_rows,
       COALESCE(SUM(reserve_qty), 0) AS locked_qty_sum
FROM wms_inventory_reserve
WHERE warehouse_id = 1
  AND sku_code = 'SKU001'
  AND reserve_status = 'LOCKED'
  AND order_no LIKE 'PT%';

-- 3) 成功预占单数应 ≈ 初始 available（100）
--    若 locked_qty_sum > 100 或 available_qty < 0 → 发生超卖，方案失败

-- 4) Redis 可用库存（在 redis-cli 执行，不在 MySQL）
-- GET flash:stock:1:SKU001
-- 期望值约为 0
