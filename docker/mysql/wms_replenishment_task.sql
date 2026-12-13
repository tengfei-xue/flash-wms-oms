-- ============================================================
-- 补货建议任务表
-- 用途：Agent 发现断货风险后，落一条真实的待办任务供采购跟进
--       而非只输出一段文字建议
-- ============================================================

CREATE TABLE IF NOT EXISTS `wms_replenishment_task` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT 'PK',
  `task_no`       VARCHAR(64)  NOT NULL COMMENT 'task no',
  `warehouse_id`  BIGINT       NOT NULL COMMENT 'warehouse id',
  `sku_id`        BIGINT       DEFAULT NULL COMMENT 'sku id',
  `sku_code`      VARCHAR(64)  NOT NULL COMMENT 'sku code',
  `suggested_qty` INT          NOT NULL COMMENT 'suggested replenish qty',
  `current_qty`   INT          NOT NULL DEFAULT 0 COMMENT 'available qty when created',
  `risk_level`    VARCHAR(16)  DEFAULT NULL COMMENT 'INFO/WARNING/CRITICAL',
  `source`        VARCHAR(32)  NOT NULL DEFAULT 'AGENT' COMMENT 'AGENT/MANUAL',
  `status`        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/DONE/CANCELLED',
  `reason`        VARCHAR(512) DEFAULT NULL COMMENT 'why replenish',
  `trace_id`      VARCHAR(64)  DEFAULT NULL COMMENT 'agent trace id',
  `operator_id`   BIGINT       DEFAULT NULL COMMENT 'operator',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted`       TINYINT      NOT NULL DEFAULT 0 COMMENT 'logical delete',
  `active_pending` TINYINT GENERATED ALWAYS AS (IF(`status`='PENDING' AND `deleted`=0,1,NULL)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pending_sku` (`warehouse_id`, `sku_code`, `active_pending`),
  UNIQUE KEY `uk_task_no` (`task_no`),
  KEY `idx_sku` (`warehouse_id`, `sku_code`),
  KEY `idx_status` (`status`),
  KEY `idx_trace` (`trace_id`),
  KEY `idx_create` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='replenishment task';
