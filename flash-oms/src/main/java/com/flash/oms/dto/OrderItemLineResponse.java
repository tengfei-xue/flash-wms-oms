package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class OrderItemLineResponse {

    private Integer lineNo;
    private String skuCode;
    private String skuName;
    private Integer quantity;
    private BigDecimal unitPrice;
    private BigDecimal lineAmount;
}
