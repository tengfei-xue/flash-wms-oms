package com.flash.oms.service.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.common.api.client.rpc.wms.InventoryClient;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.inventory.StockConfirmRequest;
import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchResponse;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.SocketTimeoutException;
import java.util.List;

/**
 * InventoryClient RPC 调用辅助：将 Feign/Result 失败统一翻译为 {@link BusinessException}
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class InventoryRpcSupport {

    private final InventoryClient inventoryClient;
    private final ObjectMapper objectMapper;

    public StockReserveBatchResponse reserveBatch(Long warehouseId, String orderNo, Long orderId,
                                                  List<ReserveLineItem> lines) {
        StockReserveBatchRequest request = new StockReserveBatchRequest();
        request.setWarehouseId(warehouseId);
        request.setOrderNo(orderNo);
        request.setOrderId(orderId);
        request.setLines(lines);
        return execute(() -> inventoryClient.reserveBatch(request), orderNo, "批量预占");
    }

    public void release(String orderNo, String reason) {
        StockReleaseRequest request = new StockReleaseRequest();
        request.setOrderNo(orderNo);
        request.setReason(reason);
        execute(() -> inventoryClient.release(request), orderNo, "释放预占");
    }

    public void confirm(String orderNo, Long warehouseId, String remark) {
        StockConfirmRequest request = new StockConfirmRequest();
        request.setOrderNo(orderNo);
        request.setWarehouseId(warehouseId);
        request.setRemark(remark);
        execute(() -> inventoryClient.confirm(request), orderNo, "出库确认");
    }

    /**
     * 封装通用的异常处理和结果校验
     * @param call RPC调用
     * @param orderNo 订单号
     * @param action 操作
     */
    private <T> T execute(RpcCall<Result<T>> call, String orderNo, String action) {
        try {
            // 执行传入的RPC调用
            Result<T> result = call.invoke();
            // 校验返回结果
            if (result == null) {
                throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                        "WMS " + action + " 响应为空: orderNo=" + orderNo);
            }
            if (!result.isSuccess()) {
                throw new BusinessException(result.getCode(),
                        result.getMessage() != null ? result.getMessage() : action + "失败");
            }
            // 返回数据
            return result.getData();
        } catch (BusinessException e) {
            throw e;
        } catch (FeignException e) {
            // 尝试将 Feign 非 2xx 响应体反序列化为统一 Result，避免硬编码 code 字符串匹配
            BusinessException parsed = tryParseFeignResult(e, action);
            if (parsed != null) {
                throw parsed;
            }
            if (isTimeout(e)) {
                throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_UNKNOWN.getCode(),
                        "WMS " + action + "超时，结果未知: orderNo=" + orderNo);
            }
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                    "WMS " + action + "调用失败: orderNo=" + orderNo + ", status=" + e.status());
        } catch (Exception e) {
            if (isTimeout(e)) {
                throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_UNKNOWN.getCode(),
                        "WMS " + action + "网络异常，结果未知: orderNo=" + orderNo);
            }
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                    "WMS " + action + "未知异常: orderNo=" + orderNo);
        }
    }

    /**
     * 解析 Feign 异常响应体为 Result，按业务码精准映射（如库存不足）
     */
    private BusinessException tryParseFeignResult(FeignException e, String action) {
        String body = e.contentUTF8();
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            Result<?> parsed = objectMapper.readValue(body, Result.class);
            if (parsed == null) {
                return null;
            }
            if (parsed.getCode() == ResultCode.STOCK_NOT_ENOUGH.getCode()) {
                String message = parsed.getMessage() != null ? parsed.getMessage() : ResultCode.STOCK_NOT_ENOUGH.getMessage();
                return new BusinessException(ResultCode.STOCK_NOT_ENOUGH.getCode(), message);
            }
            if (!parsed.isSuccess()) {
                String message = parsed.getMessage() != null ? parsed.getMessage() : action + "失败";
                return new BusinessException(parsed.getCode(), message);
            }
        } catch (Exception ignored) {
            // 响应体非 JSON 或结构不符时回退通用 Feign 异常处理
        }
        return null;
    }

    private boolean isTimeout(Throwable e) {
        if (e == null) {
            return false;
        }
        if (e instanceof SocketTimeoutException) {
            return true;
        }
        String message = e.getMessage();
        if (message != null && message.toLowerCase().contains("timed out")) {
            return true;
        }
        return isTimeout(e.getCause());
    }

    /*
    - 消除重复的异常处理代码
    - 统一RPC调用的结果校验逻辑
    - 代码更简洁、更易维护
     */
    @FunctionalInterface
    private interface RpcCall<T> {
        T invoke();
    }
}
