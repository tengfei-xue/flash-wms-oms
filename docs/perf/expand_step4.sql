-- 为待支付订单建立 LOCKED 预占，制造真实僵死场景
-- 每个订单锁 1 件，SKU 在 SKU001~SKU102 间轮询
INSERT INTO wms_inventory_reserve
(reserve_no, order_id, order_no, warehouse_id, sku_id, sku_code, reserve_qty, reserve_status, create_time)
SELECT
  CONCAT('RSV', SUBSTRING(MD5(o.order_no), 1, 16)),
  o.id,
  o.order_no,
  1,
  i.sku_id,
  i.sku_code,
  1,
  'LOCKED',
  o.create_time
FROM oms_order o
JOIN (
  SELECT sku_id, sku_code,
         ROW_NUMBER() OVER (ORDER BY id) AS rn,
         (SELECT COUNT(*) FROM wms_inventory WHERE warehouse_id = 1) AS total
  FROM wms_inventory WHERE warehouse_id = 1
) i ON i.rn = (CRC32(o.order_no) % i.total) + 1
WHERE o.order_status = 'PENDING_PAYMENT'
  AND NOT EXISTS (
    SELECT 1 FROM wms_inventory_reserve r WHERE r.order_no = o.order_no
  );
