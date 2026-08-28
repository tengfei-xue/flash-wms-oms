package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 库存预占释放请求（OMS → WMS：POST /inventory/release）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "库存预占释放请求")
public class StockReleaseRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "orderNo 不能为空")
    @Schema(description = "内部订单号")
    private String orderNo;

    @Schema(description = "释放原因，如订单取消")
    private String reason;

    @Schema(description = "操作人 ID；空则 WMS 从 SecurityContext 解析，仍无则记 0（系统）")
    private Long operatorId;
}
