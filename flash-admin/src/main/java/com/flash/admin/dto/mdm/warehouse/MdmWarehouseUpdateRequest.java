package com.flash.admin.dto.mdm.warehouse;

import lombok.Data;

@Data
public class MdmWarehouseUpdateRequest {

    private String warehouseName;
    private Integer warehouseType;
    private String province;
    private String city;
    private String district;
    private String address;
    private String contactName;
    private String contactPhone;
    private Integer status;
}
