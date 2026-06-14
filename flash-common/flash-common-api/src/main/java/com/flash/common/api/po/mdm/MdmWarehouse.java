package com.flash.common.api.po.mdm;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库/前置仓主数据模型
 * <p>
 * 映射数据库表 mdm_warehouse。管理所有履约节点的物理与地理信息。
 * 由于仓库的新增与修改频率极低，且不涉及前端高并发抢占，直接继承无锁底座 BaseEntity。
 * </p>
 *
 * @author System
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true) // 该注解用于生成 equals 和 hashCode 方法
@TableName("mdm_warehouse")
public class MdmWarehouse extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 仓库编码
     * <p>唯一索引 (uk_warehouse_code)。在 OMS 路由、WMS 库存下发时作为唯一物理节点标识</p>
     */
    private String warehouseCode;

    /**
     * 仓库名称
     */
    private String warehouseName;

    /**
     * 仓库类型
     * <p>1：前置仓（即时零售核心履约节点），2：门店仓（线下门店发货），3：大仓（RDC/区域中心仓）</p>
     */
    private Integer warehouseType;

    /**
     * 所在省份
     */
    private String province;

    /**
     * 所在城市
     */
    private String city;

    /**
     * 所在区/县
     */
    private String district;

    /**
     * 详细地址
     * <p>用于配送骑手导航取件或干线运输定位</p>
     */
    private String address;

    /**
     * 仓库联系人姓名
     */
    private String contactName;

    /**
     * 仓库联系电话
     */
    private String contactPhone;

    /**
     * 营业状态
     * <p>1：营业，0：关闭。关闭状态的仓库不再承接新订单分配</p>
     */
    private Integer status;
}
