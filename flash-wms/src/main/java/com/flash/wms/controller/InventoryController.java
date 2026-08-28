package com.flash.wms.controller;

import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.wms.dto.InventoryCreateRequest;
import com.flash.wms.dto.InventoryPageQuery;
import com.flash.wms.dto.InventoryUpdateRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.service.inventory.InventoryCrudService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库SKU库存 CRUD
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryCrudService inventoryCrudService;

    /**
     * 创建仓库SKU库存
     */
    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_WRITE + "')")
    public Result<WmsInventory> create(@Valid @RequestBody InventoryCreateRequest request) {
        return Result.success(inventoryCrudService.create(request));
    }

    /**
     * 更新仓库SKU库存
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_WRITE + "')")
    public Result<WmsInventory> update(@PathVariable Long id, @RequestBody InventoryUpdateRequest request) {
        return Result.success(inventoryCrudService.update(id, request));
    }

    /**
     * 删除仓库 SKU 库存账（仅三账全 0 可删）
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        inventoryCrudService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取仓库SKU库存
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_READ + "')")
    public Result<WmsInventory> get(@PathVariable Long id) {
        WmsInventory inventory = inventoryCrudService.getById(id);
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return Result.success(inventory);
    }

    /**
     * 分页查询仓库SKU库存
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_READ + "')")
    public Result<PageResult<WmsInventory>> page(InventoryPageQuery query) {
        return Result.success(inventoryCrudService.page(query));
    }

    /**
     * 根据仓库ID和SKU编号查询仓库SKU库存
     */
    @GetMapping("/query")
    @PreAuthorize("hasAuthority('" + PermissionCodes.WMS_INVENTORY_READ + "')")
    public Result<WmsInventory> query(
            @RequestParam Long warehouseId,
            @RequestParam String skuCode) {
        WmsInventory inventory = inventoryCrudService.query(warehouseId, skuCode);
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return Result.success(inventory);
    }
}
