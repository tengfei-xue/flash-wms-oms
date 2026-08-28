package com.flash.wms.dto;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class InventorySnapshotPageQuery extends PageQuery {

    private LocalDate snapshotDate;
    private Long warehouseId;
}
