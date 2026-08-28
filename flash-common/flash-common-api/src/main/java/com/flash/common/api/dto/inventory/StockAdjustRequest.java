package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 库存盘点调整请求（WMS：POST /inventory/adjust）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "库存盘点调整请求")
public class StockAdjustRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "warehouseId 不能为空")
    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    @Schema(description = "SKU 编码")
    private String skuCode;

    @Schema(description = "物理库存调整量")
    private int adjustPhysical;

    @Schema(description = "锁定库存调整量")
    private int adjustLocked;

    @Schema(description = "可用库存调整量")
    private int adjustAvailable;

    @NotBlank(message = "bizNo 不能为空")
    @Schema(description = "业务单号")
    private String bizNo;

    @NotBlank(message = "调整原因不能为空")
    @Schema(description = "调整原因")
    private String reason;

    @Schema(description = "操作人 ID；空则从 SecurityContext 解析，仍无则记 0（系统）")
    private Long operatorId;
}
