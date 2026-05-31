package com.flash.oms.service.support;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.client.WmsClient;
import com.flash.oms.client.WmsTimeoutException;
import com.flash.oms.client.WmsUnknownException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * WMS 预占释放在事务外执行，支持有限次重试，避免 cancel 因网络抖动永久失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsReleaseRetryHelper {

    /**
     * 最大重试次数
     */
    private static final int MAX_ATTEMPTS = 3;

    private final WmsClient wmsClient;

    /**
     * WMS释放预占，支持有限次重试
     */
    public void releaseWithRetry(String orderNo, String reason) {
        String lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                wmsClient.release(orderNo, reason);
                log.info("[WMS释放成功] 订单号 {} 第{}次尝试释放预占完成", orderNo, attempt);
                return;
            } catch (WmsTimeoutException | WmsUnknownException e) {
                lastError = e.getMessage();
                log.warn("[WMS释放未知] 订单号 {} 第{}次释放结果未知: {}", orderNo, attempt, e.getMessage());
            } catch (Exception e) {
                lastError = e.getMessage();
                log.warn("[WMS释放失败] 订单号 {} 第{}次释放失败: {}", orderNo, attempt, e.getMessage());
            }
        }
        throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(),
                "[WMS释放待重试] 订单号 " + orderNo + " 释放预占未确认成功，请重试取消操作: " + lastError);
    }
}
