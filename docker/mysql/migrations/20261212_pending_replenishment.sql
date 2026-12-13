SELECT warehouse_id, sku_code, COUNT(*) AS pending_count
FROM wms_replenishment_task WHERE status='PENDING' AND deleted=0
GROUP BY warehouse_id, sku_code HAVING COUNT(*) > 1;

ALTER TABLE wms_replenishment_task
  ADD COLUMN active_pending TINYINT GENERATED ALWAYS AS (IF(status='PENDING' AND deleted=0,1,NULL)) STORED,
  ADD UNIQUE KEY uk_pending_sku (warehouse_id, sku_code, active_pending);
