package com.flash.wms.dto.inventory;

import com.flash.wms.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class InventoryPageQuery extends PageQuery {

    private Long warehouseId;
    private String skuCode;
    /** 是否仅查低于安全库存 */
    private Boolean belowSafety;
}
