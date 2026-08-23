package com.flash.oms.service.support;

import com.flash.common.api.client.rpc.admin.MdmClient;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;

/**
 * 下单算价用 SKU 快照：经 MDM RPC 拉取主数据（id/名称/参考售价），
 * 成交价以消息中的 channelUnitPrice 为准，二者分离供漂移审计。
 * @author 薛腾飞
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class SkuSnapshotResolver {

    private final MdmClient mdmClient;

    public static void requireSkuCode(String skuCode) {
        if (!StringUtils.hasText(skuCode)) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "skuCode 不能为空");
        }
    }

    /**
     * 拉取 MDM SKU 主数据作为算价快照；成交单价由 {@link OrderAmountCalculator.LineInput#channelUnitPrice()} 单独传入。
     */
    public MdmSku resolveForPricing(String skuCode) {
        requireSkuCode(skuCode);
        MdmSku sku = unwrap(mdmClient.getSkuByCode(skuCode.trim()), "查询SKU");
        if (sku.getStatus() != null && sku.getStatus() != 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "SKU 已下架: " + skuCode);
        }
        return sku;
    }

    private <T> T unwrap(Result<T> result, String action) {
        if (result == null) {
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(), action + " 响应为空");
        }
        if (!result.isSuccess()) {
            throw new BusinessException(result.getCode(),
                    result.getMessage() != null ? result.getMessage() : action + "失败");
        }
        if (result.getData() == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), action + " 数据不存在: SKU 未维护");
        }
        return result.getData();
    }
}
