package com.flash.admin.dto.sys;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class SysUserRoleBindRequest {
    @NotNull
    private Long userId;
    @NotNull
    private Long roleId;
}
