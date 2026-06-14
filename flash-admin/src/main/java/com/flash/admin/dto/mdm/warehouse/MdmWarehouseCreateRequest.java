package com.flash.admin.dto.mdm.warehouse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MdmWarehouseCreateRequest {

    @NotBlank(message = "仓库编码不能为空")
    private String warehouseCode;

    @NotBlank(message = "仓库名称不能为空")
    private String warehouseName;

    @NotNull(message = "仓库类型不能为空")
    private Integer warehouseType;

    private String province;
    private String city;
    private String district;
    private String address;
    private String contactName;
    private String contactPhone;

    @NotNull(message = "状态不能为空")
    private Integer status;
}
