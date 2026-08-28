package com.flash.admin.dto.sys;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class SysRolePermissionAssignRequest {

    @NotEmpty(message = "权限编码列表不能为空")
    private List<String> permissionCodes;
}
