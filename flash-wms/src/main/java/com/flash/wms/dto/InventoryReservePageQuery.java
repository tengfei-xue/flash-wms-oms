package com.flash.wms.dto;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class InventoryReservePageQuery extends PageQuery {

    private String orderNo;
    private String reserveStatus;
    private Long warehouseId;
}
