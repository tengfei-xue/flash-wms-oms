package com.flash.wms.dto;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
public class InventoryFlowPageQuery extends PageQuery {

    private Long warehouseId;
    private String skuCode;
    private String bizType;
    /** 流水创建时间下限（含） */
    private LocalDateTime fromTime;
    /** 流水创建时间上限（含） */
    private LocalDateTime toTime;
}
