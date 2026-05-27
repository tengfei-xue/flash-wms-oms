package com.flash.wms.controller.inventory;

import com.flash.common.result.Result;
import com.flash.wms.dto.StockReserveRequest;
import com.flash.wms.dto.StockReserveResponse;
import com.flash.wms.dto.inventory.StockAdjustRequest;
import com.flash.wms.dto.inventory.StockConfirmRequest;
import com.flash.wms.dto.inventory.StockInboundRequest;
import com.flash.wms.dto.inventory.StockReleaseRequest;
import com.flash.wms.dto.inventory.StockReserveBatchRequest;
import com.flash.wms.dto.inventory.StockReserveBatchResponse;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.service.inventory.StockConfirmService;
import com.flash.wms.service.inventory.StockInboundAdjustService;
import com.flash.wms.service.inventory.StockReleaseService;
import com.flash.wms.service.inventory.StockReserveService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库SKU库存相关操作
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryOpsController {

    private final StockReserveService stockReserveService;
    private final StockReleaseService stockReleaseService;
    private final StockConfirmService stockConfirmService;
    private final StockInboundAdjustService stockInboundAdjustService;

    /**
     * 单笔预占，内部复用 batch
     */
    @PostMapping("/reserve")
    public Result<StockReserveResponse> reserve(@Valid @RequestBody StockReserveRequest request) {
        return Result.success(stockReserveService.reserveSingle(request));
    }

    /**
     * 批量原子预占库存
     * 触发时机：OMS 下单成功
     */
    @PostMapping("/reserve/batch")
    public Result<StockReserveBatchResponse> reserveBatch(@Valid @RequestBody StockReserveBatchRequest request) {
        return Result.success(stockReserveService.batchReserve(request));
    }

    /**
     * 释放预占库存
     * 触发时机：OMS 取消订单
     */
    @PostMapping("/release")
    public Result<Void> release(@Valid @RequestBody StockReleaseRequest request) {
        stockReleaseService.release(request);
        return Result.success();
    }

    /**
     * 确认收货
     * 触发时机： OMS 在 DELIVERING 状态调用
     */
    @PostMapping("/confirm")
    public Result<Void> confirm(@Valid @RequestBody StockConfirmRequest request) {
        stockConfirmService.confirm(request);
        return Result.success();
    }

    /**
     * 入库
     */
    @PostMapping("/inbound")
    public Result<WmsInventory> inbound(@Valid @RequestBody StockInboundRequest request) {
        return Result.success(stockInboundAdjustService.inbound(request));
    }

    /**
     * 库存调整
     */
    @PostMapping("/adjust")
    public Result<WmsInventory> adjust(@Valid @RequestBody StockAdjustRequest request) {
        return Result.success(stockInboundAdjustService.adjust(request));
    }
}
