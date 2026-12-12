-- ============================================================
-- 压测数据扩容量脚本
-- 目标：卡点订单从 201 提升到 2000+，SKU 从 2 提升到 200
-- 仅用于测试环境验证 Agent 处置能力
-- ============================================================

-- ---------- 1) 扩容 SKU 到 200 条 ----------
INSERT INTO mdm_sku (sku_code, sku_name, category_code, unit, sale_price, status, create_time, update_time, deleted)
SELECT
  CONCAT('SKU', LPAD(t.n, 3, '0')),
  CONCAT('测试商品', t.n),
  'CAT_TEST',
  '件',
  9.90,
  1, NOW(), NOW(), 0
FROM (
  SELECT 3 + a.N + b.N * 10 AS n
  FROM (SELECT 0 AS N UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
        UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
  CROSS JOIN
       (SELECT 0 AS N UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
        UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
) t
WHERE NOT EXISTS (SELECT 1 FROM mdm_sku s WHERE s.sku_code = CONCAT('SKU', LPAD(t.n, 3, '0')));

-- ---------- 2) 为每个 SKU 建库存账 ----------
INSERT INTO wms_inventory (warehouse_id, sku_id, sku_code, physical_qty, locked_qty, available_qty,
                           safety_stock, version, create_time, update_time, deleted)
SELECT 1, s.id, s.sku_code, 5000, 0, 5000, 200, 0, NOW(), NOW(), 0
FROM mdm_sku s
WHERE s.sku_code NOT IN (SELECT sku_code FROM wms_inventory WHERE warehouse_id = 1);

-- ---------- 3) 补充卡点订单到 1000 条（待支付超时） ----------
INSERT INTO oms_order
(order_no, channel_code, warehouse_id, user_id, order_status, pay_status,
 total_amount, pay_amount, item_count, total_qty,
 remark, create_time, update_time, deleted, version)
SELECT
  CONCAT('AGENTPT', LPAD(t.n, 6, '0')),
  'SELF', 1, 1, 'PENDING_PAYMENT', 0,
  9.90, 9.90, 1, 1,
  'agent load test',
  DATE_SUB(NOW(), INTERVAL (200 + t.n % 500) MINUTE),
  NOW(), 0, 0
FROM (
  SELECT a.N + b.N * 10 + c.N * 100 + 1 AS n
  FROM (SELECT 0 AS N UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
        UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) a
  CROSS JOIN
       (SELECT 0 AS N UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
        UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) b
  CROSS JOIN
       (SELECT 0 AS N UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
        UNION SELECT 5 UNION SELECT 6 UNION SELECT 7 UNION SELECT 8 UNION SELECT 9) c
) t
WHERE t.n <= 1000
  AND NOT EXISTS (SELECT 1 FROM oms_order o WHERE o.order_no = CONCAT('AGENTPT', LPAD(t.n, 6, '0')));
