package com.flash.oms.service.support;

import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;

/**
 * SKU 快照解析（临时保护逻辑，待后续 MdmClient RPC 路由替换）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class SkuSnapshotResolver {

    private SkuSnapshotResolver() {
    }

    public static void requireSkuCode(String skuCode) {
        if (!StringUtils.hasText(skuCode)) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "skuCode 不能为空");
        }
    }

    /**
     * 基于渠道成交价构建算价用 SKU 快照（不直连 OMS 本地 MDM Mapper）
     */
    public static MdmSku buildPricingSnapshot(String skuCode, BigDecimal channelUnitPrice) {
        requireSkuCode(skuCode);
        MdmSku sku = new MdmSku();
        sku.setId(0L);
        sku.setSkuCode(skuCode.trim());
        sku.setSkuName(skuCode.trim());
        sku.setSalePrice(channelUnitPrice);
        return sku;
    }
}
