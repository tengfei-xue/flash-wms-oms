package com.flash.wms.controller;

import com.flash.auth.client.constant.PermissionExpressions;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.inventory.StockReserveRequest;
import com.flash.common.api.dto.inventory.StockReserveResponse;
import com.flash.common.api.dto.inventory.StockAdjustRequest;
import com.flash.common.api.dto.inventory.StockConfirmRequest;
import com.flash.common.api.dto.inventory.StockInboundRequest;
import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchResponse;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.service.inventory.InventoryCrudService;
import com.flash.wms.service.inventory.StockConfirmService;
import com.flash.wms.service.inventory.StockInboundAdjustService;
import com.flash.wms.service.inventory.StockReleaseService;
import com.flash.wms.service.inventory.StockReserveService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库 SKU 库存操作
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryOpsController {

    private final StockReserveService stockReserveService;
    private final StockReleaseService stockReleaseService;
    private final StockConfirmService stockConfirmService;
    private final StockInboundAdjustService stockInboundAdjustService;
    private final InventoryCrudService inventoryCrudService;

    /**
     * Admin 删除 SKU 前校验是否仍有关联可用库存
     */
    @GetMapping("/check-ref/{skuId}")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<Boolean> checkRef(@PathVariable Long skuId) {
        return Result.success(inventoryCrudService.hasAvailableStockBySkuId(skuId));
    }

    /**
     * Admin 删除仓库前校验是否仍有关联可用库存
     */
    @GetMapping("/check-warehouse-ref/{warehouseId}")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<Boolean> checkWarehouseRef(@PathVariable Long warehouseId) {
        return Result.success(inventoryCrudService.hasAvailableStockByWarehouseId(warehouseId));
    }

    /**
     * 单笔预占，内部复用 batch
     */
    @PostMapping("/reserve")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<StockReserveResponse> reserve(@Valid @RequestBody StockReserveRequest request) {
        return Result.success(stockReserveService.reserveSingle(request));
    }

    /**
     * 批量原子预占库存
     */
    @PostMapping("/reserve/batch")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<StockReserveBatchResponse> reserveBatch(@Valid @RequestBody StockReserveBatchRequest request) {
        return Result.success(stockReserveService.batchReserve(request));
    }

    /**
     * 释放预占库存（OMS 取消订单）
     */
    @PostMapping("/release")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<Void> release(@Valid @RequestBody StockReleaseRequest request, HttpServletResponse response) {
        response.setIntHeader("X-Released-Qty", stockReleaseService.release(request));
        return Result.success();
    }

    /**
     * 出库确认
     */
    @PostMapping("/confirm")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<Void> confirm(@Valid @RequestBody StockConfirmRequest request) {
        stockConfirmService.confirm(request);
        return Result.success();
    }

    /**
     * 入库
     */
    @PostMapping("/inbound")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<WmsInventory> inbound(@Valid @RequestBody StockInboundRequest request) {
        return Result.success(stockInboundAdjustService.inbound(request));
    }

    /**
     * 库存调整
     */
    @PostMapping("/adjust")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<WmsInventory> adjust(@Valid @RequestBody StockAdjustRequest request) {
        return Result.success(stockInboundAdjustService.adjust(request));
    }
}
