package com.flash.admin.controller.sys;

import com.flash.admin.dto.sys.SysUserRoleBindRequest;
import com.flash.admin.service.sys.SysUserRoleAdminService;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.api.po.sys.SysUserRole;
import com.flash.common.core.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/sys/user-roles")
@RequiredArgsConstructor
public class SysUserRoleController {

    private final SysUserRoleAdminService sysUserRoleAdminService;

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_ROLE_ASSIGN + "')")
    public Result<SysUserRole> bind(@Valid @RequestBody SysUserRoleBindRequest request) {
        return Result.success(sysUserRoleAdminService.bind(request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_ROLE_ASSIGN + "')")
    public Result<Void> unbind(@PathVariable Long id) {
        sysUserRoleAdminService.unbind(id);
        return Result.success();
    }

    @GetMapping("/user/{userId}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_READ + "')")
    public Result<List<SysUserRole>> listByUser(@PathVariable Long userId) {
        return Result.success(sysUserRoleAdminService.listByUserId(userId));
    }
}
