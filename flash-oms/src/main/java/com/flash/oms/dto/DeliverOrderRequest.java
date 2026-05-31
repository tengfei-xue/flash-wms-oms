package com.flash.oms.dto;

import lombok.Data;

/**
 * 配送出库请求（DELIVERING）
 */
@Data
public class DeliverOrderRequest {

    /** 备注：将透传到 WMS confirm 流水备注 */
    private String remark;
}

