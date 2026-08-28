package com.flash.admin.controller.sys;

import com.flash.admin.dto.sys.SysRolePermissionAssignRequest;
import com.flash.admin.service.sys.SysPermissionAdminService;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.api.po.sys.SysPermission;
import com.flash.common.core.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/sys/permissions")
@RequiredArgsConstructor
public class SysPermissionController {

    private final SysPermissionAdminService sysPermissionAdminService;

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_PERMISSION_READ + "')")
    public Result<List<SysPermission>> listAll() {
        return Result.success(sysPermissionAdminService.listAll());
    }

    @GetMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_PERMISSION_READ + "')")
    public Result<List<String>> listByRole(@PathVariable Long roleId) {
        return Result.success(sysPermissionAdminService.listPermissionCodesByRoleId(roleId));
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_PERMISSION_ASSIGN + "')")
    public Result<Void> assignRolePermissions(@PathVariable Long roleId,
                                              @Valid @RequestBody SysRolePermissionAssignRequest request) {
        sysPermissionAdminService.assignRolePermissions(roleId, request);
        return Result.success();
    }
}
