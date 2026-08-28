package com.flash.admin.controller.mdm;

import com.flash.common.api.po.mdm.MdmWarehouse;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.warehouse.MdmWarehouseCreateRequest;
import com.flash.admin.dto.mdm.warehouse.MdmWarehousePageQuery;
import com.flash.admin.dto.mdm.warehouse.MdmWarehouseUpdateRequest;
import com.flash.admin.service.mdm.MdmWarehouseService;
import com.flash.auth.client.constant.PermissionCodes;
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

import java.util.List;

/**
 * 仓库管理
 */
@RestController
@RequestMapping("/mdm/warehouses")
@RequiredArgsConstructor
public class MdmWarehouseController {

    private final MdmWarehouseService mdmWarehouseService;

    /**
     * 创建仓库
     */
    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmWarehouse> create(@Valid @RequestBody MdmWarehouseCreateRequest request) {
        return Result.success(mdmWarehouseService.create(request));
    }

    /**
     * 更新仓库
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmWarehouse> update(@PathVariable Long id, @RequestBody MdmWarehouseUpdateRequest request) {
        return Result.success(mdmWarehouseService.update(id, request));
    }

    /**
     * 删除仓库
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        mdmWarehouseService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取仓库
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<MdmWarehouse> get(@PathVariable Long id) {
        return Result.success(mdmWarehouseService.getById(id));
    }

    /**
     * 分页查询仓库
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<PageResult<MdmWarehouse>> page(MdmWarehousePageQuery query) {
        return Result.success(mdmWarehouseService.page(query));
    }

    /**
     * 获取所有启用的仓库
     */
    @GetMapping("/all")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<List<MdmWarehouse>> listAllEnabled() {
        return Result.success(mdmWarehouseService.listAllEnabled());
    }
}
