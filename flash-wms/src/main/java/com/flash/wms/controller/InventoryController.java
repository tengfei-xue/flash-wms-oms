package com.flash.wms.controller;

import com.flash.common.result.Result;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.dto.StockDeductRequest;
import com.flash.wms.dto.StockDeductResponse;
import com.flash.wms.service.InventoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
@Tag(name = "库存管理")

public class InventoryController {

    private final InventoryService inventoryService;

    @Operation(summary = "库存扣减")
    @PostMapping("/deduct")
    public Result<StockDeductResponse> deduct(@Valid @RequestBody StockDeductRequest request) {
        StockDeductResponse response = inventoryService.deduct(request.getSkuId(), request.getQuantity());
        return Result.success(response);
    }
    @Operation(summary = "库存统计")
    @GetMapping("/stats")
    public Result<List<InventoryStatsResponse>> stats() {
        return Result.success(inventoryService.listStats());
    }
}
