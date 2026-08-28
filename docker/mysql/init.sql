
CREATE DATABASE IF NOT EXISTS flash_wms_oms DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE flash_wms_oms;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ==================== 系统权限 sys_ ====================

DROP TABLE IF EXISTS sys_role_permission;
DROP TABLE IF EXISTS sys_permission;
DROP TABLE IF EXISTS sys_user_role;
DROP TABLE IF EXISTS sys_role;
DROP TABLE IF EXISTS sys_user;

CREATE TABLE sys_user (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    username        VARCHAR(64)  NOT NULL COMMENT '登录用户名',
    password        VARCHAR(128) NOT NULL COMMENT '密码（BCrypt）',
    nickname        VARCHAR(64)  NULL COMMENT '昵称',
    phone           VARCHAR(20)  NULL COMMENT '手机号',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0禁用',
    create_by       BIGINT       NULL COMMENT '创建人ID',
    update_by       BIGINT       NULL COMMENT '更新人ID',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    KEY idx_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

CREATE TABLE sys_role (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    role_code       VARCHAR(32)  NOT NULL COMMENT '角色编码',
    role_name       VARCHAR(64)  NOT NULL COMMENT '角色名称',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0禁用',
    remark          VARCHAR(256) NULL COMMENT '备注',
    create_by       BIGINT       NULL COMMENT '创建人ID',
    update_by       BIGINT       NULL COMMENT '更新人ID',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统角色表';

CREATE TABLE sys_user_role (
    id              BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id         BIGINT   NOT NULL COMMENT '用户ID',
    role_id         BIGINT   NOT NULL COMMENT '角色ID',
    create_time     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id),
    KEY idx_role_id (role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户角色关联表';

CREATE TABLE sys_permission (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    perm_code       VARCHAR(64)  NOT NULL COMMENT '权限编码，如 oms:order:read',
    perm_name       VARCHAR(64)  NOT NULL COMMENT '权限名称',
    resource_type   VARCHAR(32)  NULL COMMENT '资源类型：API/MENU/BUTTON',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0禁用',
    remark          VARCHAR(256) NULL COMMENT '备注',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_perm_code (perm_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统权限表';

CREATE TABLE sys_role_permission (
    id              BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    role_id         BIGINT   NOT NULL COMMENT '角色ID',
    permission_id   BIGINT   NOT NULL COMMENT '权限ID',
    create_time     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission_id),
    KEY idx_permission_id (permission_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色权限关联表';

-- ==================== 主数据 mdm_ ====================

DROP TABLE IF EXISTS mdm_sku_supplier;
DROP TABLE IF EXISTS mdm_supplier;
DROP TABLE IF EXISTS mdm_sku;
DROP TABLE IF EXISTS mdm_warehouse;
DROP TABLE IF EXISTS mdm_channel;

CREATE TABLE mdm_channel (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    channel_code    VARCHAR(32)  NOT NULL COMMENT '渠道编码：MEITUAN/ELEME/JDDJ/SELF',
    channel_name    VARCHAR(64)  NOT NULL COMMENT '渠道名称',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_channel_code (channel_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='销售渠道字典表';

CREATE TABLE mdm_warehouse (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    warehouse_code  VARCHAR(32)  NOT NULL COMMENT '仓库编码',
    warehouse_name  VARCHAR(128) NOT NULL COMMENT '仓库名称',
    warehouse_type  TINYINT      NOT NULL DEFAULT 1 COMMENT '仓库类型：1前置仓 2门店仓 3大仓',
    province        VARCHAR(32)  NULL COMMENT '省',
    city            VARCHAR(32)  NULL COMMENT '市',
    district        VARCHAR(32)  NULL COMMENT '区',
    address         VARCHAR(256) NULL COMMENT '详细地址',
    contact_name    VARCHAR(64)  NULL COMMENT '联系人',
    contact_phone   VARCHAR(20)  NULL COMMENT '联系电话',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1营业 0关闭',
    create_by       BIGINT       NULL COMMENT '创建人ID',
    update_by       BIGINT       NULL COMMENT '更新人ID',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_warehouse_code (warehouse_code),
    KEY idx_city_status (city, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仓库/前置仓主数据表';

CREATE TABLE mdm_sku (
    id              BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    sku_code        VARCHAR(64)    NOT NULL COMMENT 'SKU编码（对外/API/Redis）',
    sku_name        VARCHAR(128)   NOT NULL COMMENT '商品名称',
    category_code   VARCHAR(32)    NULL COMMENT '类目编码',
    unit            VARCHAR(16)    NULL COMMENT '计量单位',
    shelf_life_days INT            NULL COMMENT '保质期天数',
    is_fresh        TINYINT        NOT NULL DEFAULT 0 COMMENT '是否生鲜：1是 0否',
    bar_code        VARCHAR(64)    NULL COMMENT '条码',
    sale_price      DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '参考售价',
    status          TINYINT        NOT NULL DEFAULT 1 COMMENT '状态：1上架 0下架',
    create_by       BIGINT         NULL COMMENT '创建人ID',
    update_by       BIGINT         NULL COMMENT '更新人ID',
    create_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sku_code (sku_code),
    KEY idx_category (category_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU商品主数据表';

CREATE TABLE mdm_supplier (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    supplier_code   VARCHAR(32)  NOT NULL COMMENT '供应商编码',
    supplier_name   VARCHAR(128) NOT NULL COMMENT '供应商名称',
    lead_time_days  INT          NOT NULL DEFAULT 3 COMMENT '默认到货周期（天）',
    contact_phone   VARCHAR(20)  NULL COMMENT '联系电话',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_supplier_code (supplier_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='供应商主数据表';

CREATE TABLE mdm_sku_supplier (
    id              BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    sku_id          BIGINT         NOT NULL COMMENT 'SKU主键',
    supplier_id     BIGINT         NOT NULL COMMENT '供应商主键',
    is_primary      TINYINT        NOT NULL DEFAULT 1 COMMENT '是否主供：1是 0否',
    lead_time_days  INT            NULL COMMENT '到货周期（天），空则取供应商默认',
    purchase_price  DECIMAL(12, 2) NULL COMMENT '采购价',
    create_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sku_supplier (sku_id, supplier_id),
    KEY idx_supplier_id (supplier_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU供应商关系表';

-- ==================== 订单 oms_ ====================

DROP TABLE IF EXISTS oms_order_status_log;
DROP TABLE IF EXISTS oms_order_delivery;
DROP TABLE IF EXISTS oms_order_item;
DROP TABLE IF EXISTS oms_order;

CREATE TABLE oms_order (
    id                      BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_no                VARCHAR(64)    NOT NULL COMMENT '内部订单号',
    channel_code            VARCHAR(32)    NOT NULL COMMENT '渠道编码',
    platform_order_no       VARCHAR(64)    NULL COMMENT '平台订单号',
    warehouse_id            BIGINT         NOT NULL COMMENT '履约仓库ID',
    user_id                 BIGINT         NOT NULL COMMENT '用户ID',
    order_status            VARCHAR(32)    NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT '订单状态',
    pay_status              TINYINT        NOT NULL DEFAULT 0 COMMENT '支付状态：0待付 1已付 2已退',
    total_amount            DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '订单总额',
    pay_amount              DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '实付金额',
    discount_amount         DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '优惠金额',
    delivery_fee            DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '配送费',
    item_count              INT            NOT NULL DEFAULT 0 COMMENT '商品行数',
    total_qty               INT            NOT NULL DEFAULT 0 COMMENT '商品总件数',
    pay_time                DATETIME       NULL COMMENT '支付时间',
    expect_delivery_time    DATETIME       NULL COMMENT '期望送达时间',
    sign_time               DATETIME       NULL COMMENT '签收时间',
    cancel_reason           VARCHAR(256)   NULL COMMENT '取消原因',
    remark                  VARCHAR(512)   NULL COMMENT '备注',
    version                 INT            NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    create_by               BIGINT         NULL COMMENT '创建人ID',
    update_by               BIGINT         NULL COMMENT '更新人ID',
    create_time             DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time             DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted                 TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    UNIQUE KEY uk_channel_platform (channel_code, platform_order_no),
    KEY idx_wh_status_time (warehouse_id, order_status, create_time),
    KEY idx_user_create (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单头表';

CREATE TABLE oms_order_item (
    id              BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id        BIGINT         NOT NULL COMMENT '订单头ID',
    order_no        VARCHAR(64)    NOT NULL COMMENT '订单号（冗余）',
    line_no         INT            NOT NULL COMMENT '行号',
    sku_id          BIGINT         NOT NULL COMMENT 'SKU主键',
    sku_code        VARCHAR(64)    NOT NULL COMMENT 'SKU编码（快照）',
    sku_name        VARCHAR(128)   NOT NULL COMMENT '商品名称（快照）',
    unit_price      DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '成交单价',
    quantity        INT            NOT NULL COMMENT '购买数量',
    line_amount     DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '行金额',
    item_status     VARCHAR(32)    NOT NULL DEFAULT 'NORMAL' COMMENT '行状态：NORMAL/REFUND/CANCEL',
    create_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_line (order_id, line_no),
    KEY idx_order_no (order_no),
    KEY idx_sku_id (sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单行表';

CREATE TABLE oms_order_status_log (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id        BIGINT       NOT NULL COMMENT '订单头ID',
    order_no        VARCHAR(64)  NOT NULL COMMENT '订单号',
    from_status     VARCHAR(32)  NULL COMMENT '原状态',
    to_status       VARCHAR(32)  NOT NULL COMMENT '目标状态',
    event_code      VARCHAR(32)  NOT NULL COMMENT '事件编码：PAY/ALLOCATE/PICK/PACK/DELIVER/SIGN/CANCEL',
    operator_id     BIGINT       NOT NULL DEFAULT 0 COMMENT '操作人ID，0表示系统',
    operator_type   VARCHAR(16)  NOT NULL DEFAULT 'SYSTEM' COMMENT '操作人类型：SYSTEM/USER/RIDER/CS',
    remark          VARCHAR(256) NULL COMMENT '备注',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (id),
    KEY idx_order_time (order_id, create_time),
    KEY idx_order_no (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单状态流转日志表';

CREATE TABLE oms_order_delivery (
    id                  BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id            BIGINT         NOT NULL COMMENT '订单头ID',
    order_no            VARCHAR(64)    NOT NULL COMMENT '订单号',
    receiver_name       VARCHAR(64)    NOT NULL COMMENT '收货人姓名',
    receiver_phone      VARCHAR(20)    NOT NULL COMMENT '收货人电话',
    receiver_province   VARCHAR(32)    NULL COMMENT '省',
    receiver_city       VARCHAR(32)    NULL COMMENT '市',
    receiver_district   VARCHAR(32)    NULL COMMENT '区',
    receiver_address    VARCHAR(256)   NOT NULL COMMENT '详细地址',
    receiver_lng        DECIMAL(10, 6) NULL COMMENT '经度',
    receiver_lat        DECIMAL(10, 6) NULL COMMENT '纬度',
    rider_name          VARCHAR(64)    NULL COMMENT '骑手姓名',
    rider_phone         VARCHAR(20)    NULL COMMENT '骑手电话',
    delivery_status     VARCHAR(32)    NOT NULL DEFAULT 'WAIT_RIDER' COMMENT '配送状态：WAIT_RIDER/DELIVERING/SIGNED',
    latest_track_msg    VARCHAR(512)   NULL COMMENT '最新物流描述',
    create_time         DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time         DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_id (order_id),
    UNIQUE KEY uk_order_no (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单配送履约表';

-- ==================== 仓储 wms_ ====================

DROP TABLE IF EXISTS wms_inventory_flow;
DROP TABLE IF EXISTS wms_inventory_reserve;
DROP TABLE IF EXISTS wms_inventory_snapshot;
DROP TABLE IF EXISTS wms_inventory;

CREATE TABLE wms_inventory (
    id                  BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    warehouse_id        BIGINT   NOT NULL COMMENT '仓库ID',
    sku_id              BIGINT   NOT NULL COMMENT 'SKU主键',
    sku_code            VARCHAR(64) NOT NULL COMMENT 'SKU编码（冗余）',
    physical_qty        INT      NOT NULL DEFAULT 0 COMMENT '物理库存',
    locked_qty          INT      NOT NULL DEFAULT 0 COMMENT '锁定库存',
    available_qty       INT      NOT NULL DEFAULT 0 COMMENT '可用库存',
    safety_stock        INT      NOT NULL DEFAULT 0 COMMENT '安全库存',
    version             INT      NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    last_inbound_time   DATETIME NULL COMMENT '最后入库时间',
    last_outbound_time  DATETIME NULL COMMENT '最后出库时间',
    create_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT  NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wh_sku (warehouse_id, sku_id),
    KEY idx_sku_wh (sku_id, warehouse_id),
    CONSTRAINT chk_inventory_balance CHECK (physical_qty = available_qty + locked_qty)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仓库SKU库存表（三账）';

CREATE TABLE wms_inventory_reserve (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    reserve_no      VARCHAR(64)  NOT NULL COMMENT '预占单号',
    order_id        BIGINT       NOT NULL COMMENT '订单头ID',
    order_no        VARCHAR(64)  NOT NULL COMMENT '订单号',
    order_item_id   BIGINT       NULL COMMENT '订单行ID',
    warehouse_id    BIGINT       NOT NULL COMMENT '仓库ID',
    sku_id          BIGINT       NOT NULL COMMENT 'SKU主键',
    sku_code        VARCHAR(64)  NOT NULL COMMENT 'SKU编码',
    reserve_qty     INT          NOT NULL COMMENT '预占数量',
    reserve_status  VARCHAR(16)  NOT NULL DEFAULT 'LOCKED' COMMENT '状态：LOCKED/DEDUCTED/RELEASED',
    expire_time     DATETIME     NULL COMMENT '预占过期时间',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0否 1是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_reserve_no (reserve_no),
    KEY idx_order_no (order_no),
    KEY idx_wh_sku_status (warehouse_id, sku_id, reserve_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存预占/锁定明细表';

CREATE TABLE wms_inventory_flow (
    id                  BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    flow_no             VARCHAR(64) NOT NULL COMMENT '流水号',
    warehouse_id        BIGINT   NOT NULL COMMENT '仓库ID',
    sku_id              BIGINT   NOT NULL COMMENT 'SKU主键',
    sku_code            VARCHAR(64) NOT NULL COMMENT 'SKU编码',
    biz_type            VARCHAR(16) NOT NULL COMMENT '业务类型：INBOUND/OUTBOUND/LOCK/UNLOCK/ADJUST',
    biz_no              VARCHAR(64) NOT NULL COMMENT '业务单号',
    change_physical     INT      NOT NULL DEFAULT 0 COMMENT '物理库存变动量',
    change_locked       INT      NOT NULL DEFAULT 0 COMMENT '锁定库存变动量',
    change_available    INT      NOT NULL DEFAULT 0 COMMENT '可用库存变动量',
    before_physical     INT      NOT NULL DEFAULT 0 COMMENT '变动前物理库存',
    after_physical      INT      NOT NULL DEFAULT 0 COMMENT '变动后物理库存',
    before_locked       INT      NOT NULL DEFAULT 0 COMMENT '变动前锁定库存',
    after_locked        INT      NOT NULL DEFAULT 0 COMMENT '变动后锁定库存',
    before_available    INT      NOT NULL DEFAULT 0 COMMENT '变动前可用库存',
    after_available     INT      NOT NULL DEFAULT 0 COMMENT '变动后可用库存',
    remark              VARCHAR(256) NULL COMMENT '备注',
    operator_id         BIGINT   NOT NULL DEFAULT 0 COMMENT '操作人ID',
    create_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_flow_no (flow_no),
    KEY idx_wh_sku_time (warehouse_id, sku_id, create_time),
    KEY idx_biz (biz_type, biz_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存流水表';

CREATE TABLE wms_inventory_snapshot (
    id                  BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    snapshot_date       DATE     NOT NULL COMMENT '快照日期',
    warehouse_id        BIGINT   NOT NULL COMMENT '仓库ID',
    sku_id              BIGINT   NOT NULL COMMENT 'SKU主键',
    sku_code            VARCHAR(64) NOT NULL COMMENT 'SKU编码',
    physical_qty        INT      NOT NULL DEFAULT 0 COMMENT '日终物理库存',
    available_qty       INT      NOT NULL DEFAULT 0 COMMENT '日终可用库存',
    locked_qty          INT      NOT NULL DEFAULT 0 COMMENT '日终锁定库存',
    daily_out_qty       INT      NOT NULL DEFAULT 0 COMMENT '当日出库量',
    daily_sales_qty     INT      NOT NULL DEFAULT 0 COMMENT '当日销量',
    turnover_days       DECIMAL(10, 2) NULL COMMENT '周转天数',
    create_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_snapshot (snapshot_date, warehouse_id, sku_id),
    KEY idx_wh_date (warehouse_id, snapshot_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存日终快照表';

-- ==================== AI 辅助 ai_ ====================

DROP TABLE IF EXISTS ai_cs_suggestion_log;
DROP TABLE IF EXISTS ai_inventory_alert;

CREATE TABLE ai_inventory_alert (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    alert_no        VARCHAR(64)  NOT NULL COMMENT '预警编号',
    alert_level     VARCHAR(16)  NOT NULL COMMENT '预警级别：INFO/WARNING/CRITICAL',
    summary         TEXT         NOT NULL COMMENT '预警摘要',
    risk_items_json JSON         NULL COMMENT '风险SKU列表JSON',
    meta_json       JSON         NULL COMMENT '预警元数据JSON（dataSource/generationSource等）',
    payload_json    JSON         NULL COMMENT '完整预警响应JSON，供 /history 直接反序列化',
    generated_at    DATETIME     NOT NULL COMMENT '生成时间',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_alert_no (alert_no),
    KEY idx_generated_at (generated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI库存预警记录表';

CREATE TABLE ai_cs_suggestion_log (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_no            VARCHAR(64)  NOT NULL COMMENT '订单号',
    complaint           VARCHAR(512) NOT NULL COMMENT '用户投诉内容',
    suggestion          TEXT         NOT NULL COMMENT '推荐话术',
    referenced_sops     VARCHAR(512) NULL COMMENT '引用SOP标题，逗号分隔',
    source              VARCHAR(16)  NOT NULL DEFAULT 'rules' COMMENT '来源：llm/rules',
    create_time         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_order_no (order_no),
    KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI客服话术推荐日志表';

SET FOREIGN_KEY_CHECKS = 1;

-- ==================== 种子数据 ====================

-- 默认管理员：admin / admin123
INSERT INTO sys_user (id, username, password, nickname, phone, status)
VALUES (1, 'admin', '$2b$10$UwYsn2bGWqzREh7OXFm9seIT2/XE52l9PL7La65yr2izyeKvb8vLa', '管理员', '13800000000', 1)
ON DUPLICATE KEY UPDATE username = VALUES(username);

INSERT INTO sys_role (id, role_code, role_name, status)
VALUES (1, 'ADMIN', '系统管理员', 1),
       (2, 'WAREHOUSE_OP', '仓管员', 1),
       (3, 'CS', '客服', 1)
ON DUPLICATE KEY UPDATE role_name = VALUES(role_name);

INSERT INTO sys_user_role (user_id, role_id) VALUES (1, 1)
ON DUPLICATE KEY UPDATE user_id = VALUES(user_id);

INSERT INTO sys_permission (id, perm_code, perm_name, resource_type, status) VALUES
(1, 'sys:user:read', '用户查询', 'API', 1),
(2, 'sys:user:write', '用户维护', 'API', 1),
(3, 'sys:role:read', '角色查询', 'API', 1),
(4, 'sys:role:write', '角色维护', 'API', 1),
(5, 'sys:permission:read', '权限查询', 'API', 1),
(6, 'sys:permission:assign', '权限分配', 'API', 1),
(7, 'oms:order:read', '订单查询', 'API', 1),
(8, 'oms:order:write', '订单操作', 'API', 1),
(9, 'wms:inventory:read', '库存查询', 'API', 1),
(10, 'wms:inventory:write', '库存操作', 'API', 1),
(11, 'mdm:read', '主数据查询', 'API', 1),
(12, 'mdm:write', '主数据维护', 'API', 1),
(13, 'sys:user-role:assign', '用户角色分配', 'API', 1),
(14, 'admin:ai:read', 'AI能力查询', 'API', 1)
ON DUPLICATE KEY UPDATE perm_name = VALUES(perm_name);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 1, id FROM sys_permission
ON DUPLICATE KEY UPDATE role_id = VALUES(role_id);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 2, id FROM sys_permission WHERE perm_code LIKE 'wms:%' OR perm_code = 'mdm:read'
ON DUPLICATE KEY UPDATE role_id = VALUES(role_id);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 3, id FROM sys_permission WHERE perm_code LIKE 'oms:%' OR perm_code = 'mdm:read'
ON DUPLICATE KEY UPDATE role_id = VALUES(role_id);

INSERT INTO mdm_channel (id, channel_code, channel_name, status) VALUES
(1, 'MEITUAN', '美团闪购', 1),
(2, 'ELEME', '饿了么', 1),
(3, 'JDDJ', '京东到家', 1),
(4, 'SELF', '自营小程序', 1)
ON DUPLICATE KEY UPDATE channel_name = VALUES(channel_name);

INSERT INTO mdm_warehouse (id, warehouse_code, warehouse_name, warehouse_type, city, address, status) VALUES
(1, 'WH-SH-001', '上海浦东前置仓', 1, '上海', '浦东新区张江路88号', 1)
ON DUPLICATE KEY UPDATE warehouse_name = VALUES(warehouse_name);

INSERT INTO mdm_sku (id, sku_code, sku_name, category_code, unit, shelf_life_days, is_fresh, sale_price, status) VALUES
(1, 'SKU001', '有机西兰花 500g', 'FRESH_VEG', '份', 3, 1, 12.90, 1),
(2, 'SKU002', '鲜牛奶 1L', 'DAIRY', '盒', 7, 1, 18.50, 1)
ON DUPLICATE KEY UPDATE sku_name = VALUES(sku_name);

INSERT INTO mdm_supplier (id, supplier_code, supplier_name, lead_time_days, status) VALUES
(1, 'SUP001', '鲜绿农产品供应商', 2, 1),
(2, 'SUP002', '晨光乳业', 1, 1)
ON DUPLICATE KEY UPDATE supplier_name = VALUES(supplier_name);

INSERT INTO mdm_sku_supplier (sku_id, supplier_id, is_primary, lead_time_days, purchase_price) VALUES
(1, 1, 1, 2, 8.50),
(2, 2, 1, 1, 12.00)
ON DUPLICATE KEY UPDATE is_primary = VALUES(is_primary);

INSERT INTO wms_inventory (warehouse_id, sku_id, sku_code, physical_qty, locked_qty, available_qty, safety_stock) VALUES
(1, 1, 'SKU001', 1000, 0, 1000, 100),
(1, 2, 'SKU002', 500, 0, 500, 50)
ON DUPLICATE KEY UPDATE
    sku_code = VALUES(sku_code),
    physical_qty = VALUES(physical_qty),
    available_qty = VALUES(available_qty);
