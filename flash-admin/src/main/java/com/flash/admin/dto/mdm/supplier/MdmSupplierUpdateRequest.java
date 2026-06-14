package com.flash.admin.dto.mdm.supplier;

import lombok.Data;

@Data
public class MdmSupplierUpdateRequest {

    private String supplierName;
    private Integer leadTimeDays;
    private String contactPhone;
    private Integer status;
}
