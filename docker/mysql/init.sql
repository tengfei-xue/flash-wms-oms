CREATE DATABASE IF NOT EXISTS flash_wms_oms DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE flash_wms_oms;

-- 用户表（flash-auth）
CREATE TABLE IF NOT EXISTS sys_user (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    username    VARCHAR(64)  NOT NULL UNIQUE,
    password    VARCHAR(128) NOT NULL,
    nickname    VARCHAR(64),
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted     TINYINT      NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO sys_user (username, password, nickname)
VALUES ('admin', '$2a$10$N.zmdr9k7uOCQb376NoUnuTJ8iAt6Z5EHsM8lE9lBOsl7iAt6Z5EH', '管理员')
ON DUPLICATE KEY UPDATE username = username;

-- 订单表（flash-oms）
CREATE TABLE IF NOT EXISTS oms_order (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_no      VARCHAR(64)  NOT NULL UNIQUE,
    user_id       BIGINT       NOT NULL,
    sku_id        VARCHAR(64)  NOT NULL,
    quantity      INT          NOT NULL,
    status        VARCHAR(32)  NOT NULL DEFAULT 'PENDING_PAYMENT',
    total_amount  DECIMAL(12,2) NOT NULL DEFAULT 0,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted       TINYINT      NOT NULL DEFAULT 0,
    INDEX idx_order_user (user_id),
    INDEX idx_order_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 库存表（flash-wms）
CREATE TABLE IF NOT EXISTS wms_inventory (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    sku_id        VARCHAR(64)  NOT NULL UNIQUE,
    sku_name      VARCHAR(128) NOT NULL,
    warehouse_id  VARCHAR(64)  NOT NULL DEFAULT 'WH001',
    stock         INT          NOT NULL DEFAULT 0,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted       TINYINT      NOT NULL DEFAULT 0,
    INDEX idx_inventory_warehouse (warehouse_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO wms_inventory (sku_id, sku_name, warehouse_id, stock)
VALUES ('SKU001', '有机西兰花 500g', 'WH001', 1000),
       ('SKU002', '鲜牛奶 1L', 'WH001', 500)
ON DUPLICATE KEY UPDATE sku_id = sku_id;
