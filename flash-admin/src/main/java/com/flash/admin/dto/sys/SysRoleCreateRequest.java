package com.flash.admin.dto.sys;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SysRoleCreateRequest {
    @NotBlank
    private String roleCode;
    @NotBlank
    private String roleName;
    private Integer status = 1;
    private String remark;
}
