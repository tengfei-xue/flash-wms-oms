package com.flash.admin.controller.sys;

import com.flash.admin.dto.sys.SysRoleCreateRequest;
import com.flash.admin.dto.sys.SysRolePageQuery;
import com.flash.admin.dto.sys.SysRoleUpdateRequest;
import com.flash.admin.service.sys.SysRoleAdminService;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.api.dto.common.PageResult;
import com.flash.common.api.po.sys.SysRole;
import com.flash.common.core.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sys/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleAdminService sysRoleAdminService;

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_WRITE + "')")
    public Result<SysRole> create(@Valid @RequestBody SysRoleCreateRequest request) {
        return Result.success(sysRoleAdminService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_WRITE + "')")
    public Result<SysRole> update(@PathVariable Long id, @RequestBody SysRoleUpdateRequest request) {
        return Result.success(sysRoleAdminService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        sysRoleAdminService.delete(id);
        return Result.success();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_READ + "')")
    public Result<SysRole> get(@PathVariable Long id) {
        return Result.success(sysRoleAdminService.getById(id));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_ROLE_READ + "')")
    public Result<PageResult<SysRole>> page(SysRolePageQuery query) {
        return Result.success(sysRoleAdminService.page(query));
    }
}
