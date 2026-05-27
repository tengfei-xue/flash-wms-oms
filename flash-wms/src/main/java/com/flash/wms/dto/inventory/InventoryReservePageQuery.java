package com.flash.wms.dto.inventory;

import com.flash.wms.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 库存预留分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InventoryReservePageQuery extends PageQuery {

    /**
     * 订单号
     */
    private String orderNo;
    /**
     * 预留状态
     */
    private String reserveStatus;
    /**
     * 仓库ID
     */
    private Long warehouseId;
}
