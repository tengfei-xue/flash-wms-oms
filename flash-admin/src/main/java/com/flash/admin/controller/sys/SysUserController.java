package com.flash.admin.controller.sys;

import com.flash.admin.dto.sys.SysUserCreateRequest;
import com.flash.admin.dto.sys.SysUserPageQuery;
import com.flash.admin.dto.sys.SysUserUpdateRequest;
import com.flash.admin.service.sys.SysUserAdminService;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.api.dto.common.PageResult;
import com.flash.common.api.po.sys.SysUser;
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
@RequestMapping("/sys/users")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserAdminService sysUserAdminService;

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_WRITE + "')")
    public Result<SysUser> create(@Valid @RequestBody SysUserCreateRequest request) {
        return Result.success(sysUserAdminService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_WRITE + "')")
    public Result<SysUser> update(@PathVariable Long id, @RequestBody SysUserUpdateRequest request) {
        return Result.success(sysUserAdminService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        sysUserAdminService.delete(id);
        return Result.success();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_READ + "')")
    public Result<SysUser> get(@PathVariable Long id) {
        return Result.success(sysUserAdminService.getById(id));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.SYS_USER_READ + "')")
    public Result<PageResult<SysUser>> page(SysUserPageQuery query) {
        return Result.success(sysUserAdminService.page(query));
    }
}
