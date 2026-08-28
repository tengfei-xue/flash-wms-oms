package com.flash.admin.service.ai;

import com.flash.admin.dto.ai.AiAlertWebhookRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;


@Slf4j
@Service
public class AiAlertWebhookService {

    public Map<String, Object> handle(AiAlertWebhookRequest request) {
        int itemCount = request.getItems() == null ? 0 : request.getItems().size();
        log.info(
                "收到 AI 库存预警 Webhook: level={}, generatedAt={}, itemCount={}, summary={}",
                request.getLevel(),
                request.getGeneratedAt(),
                itemCount,
                request.getSummary());

        Map<String, Object> ack = new LinkedHashMap<>();
        ack.put("accepted", true);
        ack.put("level", request.getLevel());
        ack.put("itemCount", itemCount);
        ack.put("generatedAt", request.getGeneratedAt());
        return ack;
    }
}
