package com.flash.wms.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inventory")
public class Inventory extends BaseEntity {

    private String skuId;
    private String skuName;
    private String warehouseId;
    private Integer stock;
}
