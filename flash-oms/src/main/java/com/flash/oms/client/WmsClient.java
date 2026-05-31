package com.flash.oms.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * WMS 远程调用客户端
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsClient {

    private final RestTemplate restTemplate;

    @Value("${flash.wms.base-url}")
    private String wmsBaseUrl;

    /**
     * 批量原子预占（推荐）：对齐 WMS `POST /inventory/reserve/batch` 契约。
     * 说明：一单多 SKU 必须一次性预占，保证“要么全成功，要么全失败”。
     */
    public void reserveBatch(Long warehouseId, String orderNo, Long orderId, List<ReserveLine> lines) {
        Map<String, Object> body = new HashMap<>();
        body.put("warehouseId", warehouseId);
        body.put("orderNo", orderNo);
        body.put("orderId", orderId);
        List<Map<String, Object>> lineMaps = new ArrayList<>();
        for (ReserveLine line : lines) {
            Map<String, Object> m = new HashMap<>();
            m.put("skuCode", line.skuCode);
            m.put("quantity", line.quantity);
            m.put("orderItemId", line.orderItemId);
            lineMaps.add(m);
        }
        body.put("lines", lineMaps);
        postWithClassification(wmsBaseUrl + "/inventory/reserve/batch", body, orderNo, "批量预占");
        log.info("调用 WMS 批量预占成功: orderNo={}, warehouseId={}, lines={}", orderNo, warehouseId, lines.size());
    }

    /**
     * 释放预占（订单取消）：对齐 WMS `POST /inventory/release`。
     */
    public void release(String orderNo, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("orderNo", orderNo);
        body.put("reason", reason);
        postWithClassification(wmsBaseUrl + "/inventory/release", body, orderNo, "释放预占");
        log.info("调用 WMS 释放预占成功: orderNo={}", orderNo);
    }

    /**
     * 出库确认（DELIVERING）：对齐 WMS `POST /inventory/confirm`。
     */
    public void confirm(String orderNo, Long warehouseId, String remark) {
        Map<String, Object> body = new HashMap<>();
        body.put("orderNo", orderNo);
        body.put("warehouseId", warehouseId);
        body.put("remark", remark);
        postWithClassification(wmsBaseUrl + "/inventory/confirm", body, orderNo, "出库确认");
        log.info("调用 WMS 出库确认成功: orderNo={}", orderNo);
    }

    /**
     * 预占行（OMS 内部结构体，避免引入额外 common 模型）
     */
    public record ReserveLine(String skuCode, int quantity, Long orderItemId) {
    }

    /**
     * 调用 WMS 接口，并根据返回结果分类异常
     */
    @SuppressWarnings("unchecked") // 该注解表示抑制 unchecked 警告，因为这里使用了 Map.class 作为类型参数
    private void postWithClassification(String url, Map<String, Object> body, String orderNo, String action) {
        try {
            // 发送POST请求，期望返回Map类型的响应
            Object resp = restTemplate.postForObject(url, body, Map.class);
            // 解析 WMS 返回结果
            if (resp instanceof Map<?, ?> map) {
                // / 从响应中提取 "code" 字段
                Object codeObj = map.get("code");
                // 如果code是数字类型，转换为int；否则默认200（成功）
                int code = codeObj instanceof Number n ? n.intValue() : 200;
                // 如果WMS返回错误码，抛出业务异常
                if (code != 200) {
                    Object msgObj = map.containsKey("message") ? map.get("message") : null;
                    String msg = msgObj == null ? action + "失败" : String.valueOf(msgObj);
                    throw new WmsBusinessException(code, msg);
                }
            }
        } catch (WmsBusinessException e) {
            // WMS明确返回的业务错误（如库存不足），直接向上抛
            throw e;
        } catch (HttpStatusCodeException e) {
            // HTTP 4xx/5xx错误
            // 特殊处理：如果响应体包含 code:1001，转换为"库存不足"
            String bodyText = e.getResponseBodyAsString();
            if (bodyText != null && bodyText.contains("\"code\":1001")) {
                throw new WmsBusinessException(1001, "库存不足");
            }
            throw new WmsUnknownException("WMS " + action + " HTTP异常: " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            // 连接超时、读取超时等网络问题
            // 关键：超时意味着"结果未知"，可能成功也可能失败
            Throwable cause = e.getCause();
            if (cause instanceof SocketTimeoutException || e.getMessage().toLowerCase().contains("timed out")) {
                throw new WmsTimeoutException("WMS " + action + "超时，结果未知: orderNo=" + orderNo, e);
            }
            throw new WmsTimeoutException("WMS " + action + "网络异常，结果未知: orderNo=" + orderNo, e);
        } catch (Exception e) {
            throw new WmsUnknownException("WMS " + action + "未知异常: orderNo=" + orderNo, e);
        }
    }
}
