package com.flash.admin.dto.mdm.sku;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class MdmSkuPageQuery extends PageQuery {

    private String skuCode;
    private String skuName;
    private String categoryCode;
    private Integer status;
}
