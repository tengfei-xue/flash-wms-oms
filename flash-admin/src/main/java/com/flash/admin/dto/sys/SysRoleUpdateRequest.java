package com.flash.admin.dto.sys;

import lombok.Data;

@Data
public class SysRoleUpdateRequest {
    private String roleName;
    private Integer status;
    private String remark;
}
