package com.flash.common.api.client.rpc.wms;

import com.flash.common.api.client.config.AuthFeignConfiguration;
import com.flash.common.api.dto.inventory.StockConfirmRequest;
import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchResponse;
import com.flash.common.core.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 仓储服务库存 （OMS → flash-wms）
 * <p>
 * 对齐 {@code InventoryOpsController} 钱货同步核心路径：批量预占 / 释放 / 出库确认
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@FeignClient(
        name = "flash-wms",
        contextId = "remoteInventoryClient",
        path = "/inventory",
        configuration = AuthFeignConfiguration.class)
public interface InventoryClient {

    /**
     *  Admin 删除 SKU 前：校验 WMS 是否仍有关联可用库存
     */
    @GetMapping("/check-ref/{skuId}")
    Result<Boolean> checkRef(@PathVariable("skuId") Long skuId);

    /**
     * Admin 删除仓库前：校验 WMS 是否仍有关联可用库存
     */
    @GetMapping("/check-warehouse-ref/{warehouseId}")
    Result<Boolean> checkWarehouseRef(@PathVariable("warehouseId") Long warehouseId);

    /**
     *  批量预占库存（OMS）
     */
    @PostMapping("/reserve/batch")
    Result<StockReserveBatchResponse> reserveBatch(@RequestBody StockReserveBatchRequest request);

    /**
     * 释放库存
     */
    @PostMapping("/release")
    Result<Void> release(@RequestBody StockReleaseRequest request);

    /**
     *  出库确认（OMS）
     */
    @PostMapping("/confirm")
    Result<Void> confirm(@RequestBody StockConfirmRequest request);
}
