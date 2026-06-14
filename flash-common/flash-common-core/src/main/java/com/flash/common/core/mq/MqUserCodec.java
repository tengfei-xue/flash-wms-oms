package com.flash.common.core.mq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Optional;

/**
 * 操作人快照编解码器
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class MqUserCodec {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private MqUserCodec() {
    }

    /**
     * 编码
     */
    public static String encode(MqUserSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        try {
            // 将操作人快照编码为 JSON 字符串
            return OBJECT_MAPPER.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /**
     * 解码
     */
    public static Optional<MqUserSnapshot> decode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            // 将 JSON 字符串解码为操作人快照
            return Optional.of(OBJECT_MAPPER.readValue(raw, MqUserSnapshot.class));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}
