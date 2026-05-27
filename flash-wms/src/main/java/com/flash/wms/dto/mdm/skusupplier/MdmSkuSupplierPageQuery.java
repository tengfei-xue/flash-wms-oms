package com.flash.wms.dto.mdm.skusupplier;

import com.flash.wms.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class MdmSkuSupplierPageQuery extends PageQuery {

    private Long skuId;
    private Long supplierId;
}
