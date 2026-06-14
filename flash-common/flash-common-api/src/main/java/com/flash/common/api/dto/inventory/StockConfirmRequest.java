package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 出库确认请求（OMS → WMS：POST /inventory/confirm，DELIVERING 阶段）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "出库确认请求")
public class StockConfirmRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "orderNo 不能为空")
    @Schema(description = "内部订单号")
    private String orderNo;

    @NotNull(message = "warehouseId 不能为空")
    @Schema(description = "履约仓库 ID")
    private Long warehouseId;

    @Schema(description = "操作人 ID，0 表示系统")
    private Long operatorId;

    @Schema(description = "备注")
    private String remark;
}
