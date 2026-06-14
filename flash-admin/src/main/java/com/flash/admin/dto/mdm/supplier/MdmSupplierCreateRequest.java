package com.flash.admin.dto.mdm.supplier;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MdmSupplierCreateRequest {

    @NotBlank(message = "供应商编码不能为空")
    private String supplierCode;

    @NotBlank(message = "供应商名称不能为空")
    private String supplierName;

    private Integer leadTimeDays;

    private String contactPhone;

    @NotNull(message = "状态不能为空")
    private Integer status;
}
