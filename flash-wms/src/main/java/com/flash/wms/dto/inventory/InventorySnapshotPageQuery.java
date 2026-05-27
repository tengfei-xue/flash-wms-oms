package com.flash.wms.dto.inventory;

import com.flash.wms.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 库存快照分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InventorySnapshotPageQuery extends PageQuery {

    /**
     * 快照日期
     */
    private LocalDate snapshotDate;
    /**
     * 仓库ID
     */
    private Long warehouseId;
}
