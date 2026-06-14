package com.flash.oms.service.support;


import com.flash.common.core.exception.BusinessException;

import com.flash.common.core.result.ResultCode;

import lombok.RequiredArgsConstructor;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

/**
 * WMS释放库存重试辅助类
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsReleaseRetryHelper {
    // 最大重试次数
    private static final int MAX_ATTEMPTS = 3;
    // WMS远程调用
    private final InventoryRpcSupport inventoryRpcSupport;

    /**
     *   WMS释放库存重试
     */
    public void releaseWithRetry(String orderNo, String reason) {
        String lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                inventoryRpcSupport.release(orderNo, reason);
                log.info("[WMS释放成功] 订单号 {} 第{}次尝试释放预占完成", orderNo, attempt);
                return;
            } catch (BusinessException e) {
                lastError = e.getMessage();
                if (e.getCode() == ResultCode.INTERFACE_OUTER_INVOKE_UNKNOWN.getCode()) {
                    log.warn("[WMS释放未知] 订单号 {} 第{}次释放结果未知: {}", orderNo, attempt, e.getMessage());
                } else {
                    log.warn("[WMS释放失败] 订单号 {} 第{}次释放失败: {}", orderNo, attempt, e.getMessage());
                }
            } catch (Exception e) {
                lastError = e.getMessage();
                log.warn("[WMS释放失败] 订单号 {} 第{}次释放失败: {}", orderNo, attempt, e.getMessage());
            }
        }
        throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                "[WMS释放待重试] 订单号 " + orderNo + " 释放预占未确认成功，请重试取消操作: " + lastError);
    }
}


