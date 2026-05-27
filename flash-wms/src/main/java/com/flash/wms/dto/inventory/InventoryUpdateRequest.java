package com.flash.wms.dto.inventory;

import lombok.Data;

@Data
public class InventoryUpdateRequest {

    /**
     *  仅允许修改安全库存等非账务字段
     */
    private Integer safetyStock;
}
