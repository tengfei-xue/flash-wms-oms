package com.flash.common.core.mq;

import lombok.Getter;

import java.util.Collections;
import java.util.List;

/**
 * MQ 消费线程中重建的运行时身份主体（供 MyBatis 审计反射识别 getUsername/getUserId）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Getter
public class MqPrincipal {

    private final Long userId;
    private final String username;
    private final List<String> roles;

    public MqPrincipal(Long userId, String username, List<String> roles) {
        this.userId = userId;
        this.username = username;
        this.roles = roles == null ? Collections.emptyList() : List.copyOf(roles);
    }

    public static MqPrincipal systemStream() {
        return new MqPrincipal(0L, MqConstants.SYSTEM_OPERATOR_USERNAME, List.of("SYSTEM"));
    }
}
