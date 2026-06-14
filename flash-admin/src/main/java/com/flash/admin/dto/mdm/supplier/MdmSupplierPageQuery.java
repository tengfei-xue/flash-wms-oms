package com.flash.admin.dto.mdm.supplier;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class MdmSupplierPageQuery extends PageQuery {

    private String supplierCode;
    private Integer status;
}
