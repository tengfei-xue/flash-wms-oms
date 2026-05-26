package com.flash.wms.controller;

import com.flash.common.result.Result;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.dto.StockDeductRequest;
import com.flash.wms.dto.StockDeductResponse;
import com.flash.wms.dto.StockReserveRequest;
import com.flash.wms.service.InventoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping("/deduct")
    public Result<StockDeductResponse> deduct(@Valid @RequestBody StockDeductRequest request) {
        StockDeductResponse response = inventoryService.deduct(
                request.getWarehouseId(),
                request.getSkuCode(),
                request.getQuantity(),
                request.getOrderNo());
        return Result.success(response);
    }

    @PostMapping("/reserve")
    public Result<StockDeductResponse> reserve(@Valid @RequestBody StockReserveRequest request) {
        return Result.success(inventoryService.reserve(request));
    }

    @GetMapping("/stats")
    public Result<List<InventoryStatsResponse>> stats() {
        return Result.success(inventoryService.listStats());
    }
}
