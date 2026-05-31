package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

/**
 *
 */
@Data
@AllArgsConstructor
public class OrderItemLineResponse {

    /**
     * 行号
     */
    private Integer lineNo;
    /**
     * sku编码
     */
    private String skuCode;
    /**
     * sku名称
     */
    private String skuName;
    /**
     * 数量
     */
    private Integer quantity;
    /**
     * 单价
     */
    private BigDecimal unitPrice;
    /**
     * 行金额
     */
    private BigDecimal lineAmount;
}
