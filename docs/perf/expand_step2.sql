INSERT INTO wms_inventory (warehouse_id, sku_id, sku_code, physical_qty, locked_qty, available_qty,
                           safety_stock, version, create_time, update_time, deleted)
SELECT 1, s.id, s.sku_code, 5000, 0, 5000, 200, 0, NOW(), NOW(), 0
FROM mdm_sku s
WHERE NOT EXISTS (
  SELECT 1 FROM wms_inventory i WHERE i.warehouse_id = 1 AND i.sku_code = s.sku_code
);
