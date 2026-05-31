package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 订单分页结果（最小可行：避免把分页通用模型下沉到 common）
 */
@Data
@AllArgsConstructor
public class OrderPageResponse {

    /**
     * 订单摘要列表
     */
    private List<OrderSummary> records;
    private long total;
    private long pageNum;
    private long pageSize;

    /**
     * 订单摘要
     */
    @Data
    @AllArgsConstructor
    public static class OrderSummary {
        // 订单编号
        private String orderNo;
        // 渠道编号
        private String channelCode;
        // 平台订单号
        private String platformOrderNo;
        // 仓库ID
        private Long warehouseId;
        // 用户ID
        private Long userId;
        // 订单状态
        private String status;
        // 支付状态
        private Integer payStatus;
    }
}

