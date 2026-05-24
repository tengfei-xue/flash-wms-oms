package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderMessage implements Serializable {

    private String orderNo;
    private Long userId;
    private String skuId;
    private int quantity;
    private BigDecimal totalAmount;
}
