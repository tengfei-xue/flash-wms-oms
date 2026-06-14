package com.flash.admin.dto.sys;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SysUserCreateRequest {
    @NotBlank
    private String username;
    @NotBlank
    private String password;
    private String nickname;
    private String phone;
    private Integer status = 1;
}
