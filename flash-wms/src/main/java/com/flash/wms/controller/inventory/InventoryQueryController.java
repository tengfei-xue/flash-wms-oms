package com.flash.wms.controller.inventory;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.Result;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.dto.common.PageResult;
import com.flash.wms.dto.inventory.InventoryFlowPageQuery;
import com.flash.wms.dto.inventory.InventoryReservePageQuery;
import com.flash.wms.dto.inventory.InventorySnapshotPageQuery;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.entity.WmsInventorySnapshot;
import com.flash.wms.service.inventory.InventoryQueryService;
import com.flash.wms.service.inventory.InventorySnapshotService;
import com.flash.wms.service.inventory.RedisStockService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 仓库SKU库存查询
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
public class InventoryQueryController {

    private final InventoryQueryService inventoryQueryService;
    private final InventorySnapshotService inventorySnapshotService;
    private final RedisStockService redisStockService;

    /**
     * 库存统计
     */
    @GetMapping("/stats")
    public Result<List<InventoryStatsResponse>> stats() {
        return Result.success(inventoryQueryService.listStats());
    }

    /**
     * 根据订单号查询库存预占
     */
    @GetMapping("/reserve/order/{orderNo}")
    public Result<List<WmsInventoryReserve>> reserveByOrder(@PathVariable String orderNo) {
        return Result.success(inventoryQueryService.listReserveByOrderNo(orderNo));
    }

    /**
     * 库存预占分页查询
     */
    @GetMapping("/reserve")
    public Result<PageResult<WmsInventoryReserve>> pageReserve(InventoryReservePageQuery query) {
        return Result.success(inventoryQueryService.pageReserve(query));
    }

    /**
     * 库存流水分页查询
     */
    @GetMapping("/flows")
    public Result<PageResult<WmsInventoryFlow>> pageFlows(InventoryFlowPageQuery query) {
        return Result.success(inventoryQueryService.pageFlows(query));
    }

    /**
     * 根据流水号查询库存流水
     */
    @GetMapping("/flows/{flowNo}")
    public Result<WmsInventoryFlow> getFlow(@PathVariable String flowNo) {
        WmsInventoryFlow flow = inventoryQueryService.getFlowByNo(flowNo);
        if (flow == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return Result.success(flow);
    }

    /**
     * 库存快照分页查询
     */
    @GetMapping("/snapshots")
    public Result<PageResult<WmsInventorySnapshot>> pageSnapshots(InventorySnapshotPageQuery query) {
        return Result.success(inventoryQueryService.pageSnapshots(query));
    }

    /**
     * 手动触发生成每日库存快照
     */
    @PostMapping("/snapshots/trigger")
    public Result<Void> triggerSnapshot(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        // 如果传入了日期参数，则使用传入的日期参数，否则使用默认的日期参数（现在时间的前一天）
        LocalDate snapshotDate = date != null ? date : LocalDate.now().minusDays(1);
        // 调用服务层方法生成每日库存快照
        inventorySnapshotService.generateDailySnapshot(snapshotDate);
        return Result.success();
    }

    /**
     * 同步所有仓库所有SKU库存到Redis
     */
    @PostMapping("/redis/sync")
    public Result<Integer> syncAllRedis() {
        return Result.success(redisStockService.syncAllFromDb());
    }

    /**
     * 同步单个仓库单个SKU库存到Redis
     */
    @PostMapping("/redis/sync/{warehouseId}/{skuCode}")
    public Result<Void> syncOneRedis(@PathVariable Long warehouseId, @PathVariable String skuCode) {
        redisStockService.syncOneFromDb(warehouseId, skuCode);
        return Result.success();
    }
}
