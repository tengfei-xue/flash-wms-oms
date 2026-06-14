package com.flash.admin.dto.sys;

import lombok.Data;

@Data
public class SysUserUpdateRequest {
    private String nickname;
    private String phone;
    private Integer status;
    private String password;
}
