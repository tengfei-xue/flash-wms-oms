package com.flash.wms.dto.inventory;

import com.flash.wms.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 *
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InventoryFlowPageQuery extends PageQuery {

    /**
     * 仓库ID
     */
    private Long warehouseId;
    /**
     * SKU编码
     */
    private String skuCode;
    /**
     * 业务类型
     */
    private String bizType;
}
