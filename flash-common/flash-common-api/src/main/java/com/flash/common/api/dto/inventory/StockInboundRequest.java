package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 库存入库请求（WMS：POST /inventory/inbound）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "库存入库请求")
public class StockInboundRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "warehouseId 不能为空")
    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    @Schema(description = "SKU 编码")
    private String skuCode;

    @Min(value = 1, message = "入库数量必须大于 0")
    @Schema(description = "入库数量")
    private int quantity;

    @NotBlank(message = "bizNo 不能为空")
    @Schema(description = "业务单号")
    private String bizNo;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "操作人 ID；空则从 SecurityContext 解析，仍无则记 0（系统）")
    private Long operatorId;
}
