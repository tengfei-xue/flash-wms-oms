package com.flash.oms.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class WmsClient {

    private final RestTemplate restTemplate;

    @Value("${flash.wms.base-url}")
    private String wmsBaseUrl;

    public void reserveStock(Long warehouseId, String skuCode, int quantity,
                             String orderNo, Long orderId, Long orderItemId) {
        Map<String, Object> body = new HashMap<>();
        body.put("warehouseId", warehouseId);
        body.put("skuCode", skuCode);
        body.put("quantity", quantity);
        body.put("orderNo", orderNo);
        body.put("orderId", orderId);
        body.put("orderItemId", orderItemId);
        try {
            restTemplate.postForObject(wmsBaseUrl + "/inventory/reserve", body, Map.class);
            log.info("调用 WMS 预占库存成功: warehouseId={}, skuCode={}, qty={}", warehouseId, skuCode, quantity);
        } catch (Exception e) {
            log.warn("调用 WMS 预占库存失败: {}", e.getMessage());
            throw e;
        }
    }
}
