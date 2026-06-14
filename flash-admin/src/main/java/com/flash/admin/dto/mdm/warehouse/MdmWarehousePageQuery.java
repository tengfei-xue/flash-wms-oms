package com.flash.admin.dto.mdm.warehouse;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class MdmWarehousePageQuery extends PageQuery {

    private String warehouseCode;
    private String city;
    private Integer status;
}
