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

    public void deductStock(String skuId, int quantity) {
        Map<String, Object> body = new HashMap<>();
        body.put("skuId", skuId);
        body.put("quantity", quantity);
        try {
            restTemplate.postForObject(wmsBaseUrl + "/inventory/deduct", body, Map.class);
            log.info("调用 WMS 扣减库存成功: skuId={}, quantity={}", skuId, quantity);
        } catch (Exception e) {
            log.warn("调用 WMS 扣减库存失败（骨架模式可忽略）: {}", e.getMessage());
        }
    }
}
