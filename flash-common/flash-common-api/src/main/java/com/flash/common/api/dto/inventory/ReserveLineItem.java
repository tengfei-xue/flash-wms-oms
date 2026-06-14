package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 库存预占行明细（OMS → WMS 批量预占契约）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "库存预占行明细")
public class ReserveLineItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "skuCode 不能为空")
    @Schema(description = "SKU 编码", example = "SKU001")
    private String skuCode;

    @Min(value = 1, message = "数量必须大于 0")
    @Schema(description = "预占数量", example = "2")
    private int quantity;

    @Schema(description = "订单行 ID，整单预占时可为空")
    private Long orderItemId;
}
