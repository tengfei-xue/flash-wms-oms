package com.flash.wms.controller.inventory;

import com.flash.common.result.Result;
import com.flash.wms.dto.common.PageResult;
import com.flash.wms.dto.inventory.InventoryCreateRequest;
import com.flash.wms.dto.inventory.InventoryPageQuery;
import com.flash.wms.dto.inventory.InventoryUpdateRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.service.inventory.InventoryCrudService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
    public Result<WmsInventory> create(@Valid @RequestBody InventoryCreateRequest request) {
        return Result.success(inventoryCrudService.create(request));
    }

    /**
     * 更新仓库SKU库存
     */
    @PutMapping("/{id}")
    public Result<WmsInventory> update(@PathVariable Long id, @RequestBody InventoryUpdateRequest request) {
        return Result.success(inventoryCrudService.update(id, request));
    }

    /**
     * 删除仓库SKU库存
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        inventoryCrudService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取仓库SKU库存
     */
    @GetMapping("/{id}")
    public Result<WmsInventory> get(@PathVariable Long id) {
        return Result.success(inventoryCrudService.getById(id));
    }

    /**
     * 分页查询仓库SKU库存
     */
    @GetMapping
    public Result<PageResult<WmsInventory>> page(InventoryPageQuery query) {
        return Result.success(inventoryCrudService.page(query));
    }

    /**
     * 根据仓库ID和SKU编号查询仓库SKU库存
     */
    @GetMapping("/query")
    public Result<WmsInventory> query(
            @RequestParam Long warehouseId,
            @RequestParam String skuCode) {
        return Result.success(inventoryCrudService.query(warehouseId, skuCode));
    }
}
