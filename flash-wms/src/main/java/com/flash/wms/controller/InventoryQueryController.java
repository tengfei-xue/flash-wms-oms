package com.flash.wms.controller;

import com.flash.auth.client.constant.PermissionExpressions;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.wms.dto.InventoryFlowPageQuery;
import com.flash.wms.dto.InventoryReservePageQuery;
import com.flash.wms.dto.InventorySnapshotPageQuery;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.entity.WmsInventorySnapshot;
import com.flash.wms.service.inventory.InventoryQueryService;
import com.flash.wms.service.inventory.InventorySnapshotService;
import com.flash.wms.service.inventory.RedisStockService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * SKU库存查询（面向运营/管理端；服务间写操作走 {@link InventoryOpsController}）
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryQueryController {

    private final InventoryQueryService inventoryQueryService;
    private final InventorySnapshotService inventorySnapshotService;
    private final RedisStockService redisStockService;

    @GetMapping("/stats")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<List<InventoryStatsResponse>> stats() {
        return Result.success(inventoryQueryService.listStats());
    }

    @GetMapping("/reserve/order/{orderNo}")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<List<WmsInventoryReserve>> reserveByOrder(@PathVariable String orderNo) {
        return Result.success(inventoryQueryService.listReserveByOrderNo(orderNo));
    }

    @GetMapping("/reserve")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<PageResult<WmsInventoryReserve>> pageReserve(InventoryReservePageQuery query) {
        return Result.success(inventoryQueryService.pageReserve(query));
    }

    @GetMapping("/flows")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<PageResult<WmsInventoryFlow>> pageFlows(InventoryFlowPageQuery query) {
        return Result.success(inventoryQueryService.pageFlows(query));
    }

    @GetMapping("/flows/{flowNo}")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<WmsInventoryFlow> getFlow(@PathVariable String flowNo) {
        WmsInventoryFlow flow = inventoryQueryService.getFlowByNo(flowNo);
        if (flow == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return Result.success(flow);
    }

    @GetMapping("/snapshots")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_READ)
    public Result<PageResult<WmsInventorySnapshot>> pageSnapshots(InventorySnapshotPageQuery query) {
        return Result.success(inventoryQueryService.pageSnapshots(query));
    }

    @PostMapping("/snapshots/trigger")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<Void> triggerSnapshot(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate snapshotDate = date != null ? date : LocalDate.now().minusDays(1);
        inventorySnapshotService.generateDailySnapshot(snapshotDate);
        return Result.success();
    }

    @PostMapping("/redis/sync")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<Integer> syncAllRedis() {
        return Result.success(redisStockService.syncAllFromDb());
    }

    @PostMapping("/redis/sync/{warehouseId}/{skuCode}")
    @PreAuthorize(PermissionExpressions.WMS_INVENTORY_WRITE)
    public Result<Void> syncOneRedis(@PathVariable Long warehouseId, @PathVariable String skuCode) {
        redisStockService.syncOneFromDb(warehouseId, skuCode);
        return Result.success();
    }
}
