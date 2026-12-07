-- ============================================================
-- AI Agent 自主处置审计表
-- 用途：记录 Agent 每一次业务写操作的完整链路，支持追溯与回放
-- ============================================================

CREATE TABLE IF NOT EXISTS `ai_agent_action_log` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `action_id`     VARCHAR(64)  NOT NULL COMMENT '动作唯一ID（幂等键）',
  `trace_id`      VARCHAR(64)  DEFAULT NULL COMMENT 'Agent 任务追踪ID',
  `order_no`      VARCHAR(64)  NOT NULL COMMENT '关联订单号',
  `warehouse_id`  BIGINT       DEFAULT NULL COMMENT '仓库ID',
  `sku_code`      VARCHAR(64)  DEFAULT NULL COMMENT 'SKU编码',
  `card_type`     VARCHAR(32)  NOT NULL COMMENT '卡点类型：RESERVE_EXPIRED/STATUS_STUCK/PAYMENT_TIMEOUT',
  `plan_action`   VARCHAR(32)  NOT NULL COMMENT '决策动作：RELEASE_RESERVE/RETRY/CANCEL_ORDER',
  `risk_level`    VARCHAR(16)  NOT NULL COMMENT '风险等级：L1_AUTO/L2_CONFIRM/L3_MANUAL',
  `status`        VARCHAR(16)  NOT NULL DEFAULT 'PLANNED' COMMENT '状态：PLANNED/EXECUTING/SUCCESS/FAILED/SKIPPED',
  `before_state`  VARCHAR(512) DEFAULT NULL COMMENT '执行前状态快照(JSON)',
  `after_state`   VARCHAR(512) DEFAULT NULL COMMENT '执行后状态快照(JSON)',
  `verify_result` TINYINT      DEFAULT NULL COMMENT '执行后回查校验：1=通过 0=未通过',
  `reason`        VARCHAR(512) DEFAULT NULL COMMENT 'Agent 决策理由',
  `error_msg`     VARCHAR(512) DEFAULT NULL COMMENT '失败原因',
  `elapsed_ms`    INT          DEFAULT NULL COMMENT '执行耗时(ms)',
  `llm_steps`     INT          DEFAULT NULL COMMENT '本次决策消耗的推理步数',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_action_id` (`action_id`),
  KEY `idx_trace` (`trace_id`),
  KEY `idx_order` (`order_no`),
  KEY `idx_status` (`status`),
  KEY `idx_create` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI Agent 自主处置审计日志';
