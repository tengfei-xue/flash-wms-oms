package com.flash.common.core.mq;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * MQ 消息头中透传的操作人快照（与安全框架解耦的纯数据载体）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MqUserSnapshot implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long userId;
    private String username;
    private List<String> roles = Collections.emptyList();
}
