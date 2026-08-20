package com.flash.wms.service.support;

import com.flash.common.api.client.rpc.admin.MdmClient;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.api.po.mdm.MdmWarehouse;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Admin MDM 只读 RPC 辅助：将 Feign/Result 失败统一翻译为 {@link BusinessException}
 */
@Component
@RequiredArgsConstructor
public class MdmRpcSupport {

    private final MdmClient remoteMdmClient;

    /**
     * 根据SKU编码查询SKU
     */
    public MdmSku requireSkuByCode(String skuCode) {
        return unwrap(remoteMdmClient.getSkuByCode(skuCode), "查询SKU");
    }

    /**
     * 根据SKU ID查询SKU
     */
    public MdmSku requireSkuById(Long skuId) {
        return unwrap(remoteMdmClient.getSkuById(skuId), "查询SKU");
    }

    /**
     * 根据仓库ID查询仓库
     */
    public MdmWarehouse requireWarehouseById(Long warehouseId) {
        return unwrap(remoteMdmClient.getWarehouseById(warehouseId), "查询仓库");
    }

    /**
     * 解析 Feign 调用结果, 统一处理失败结果
     */
    private <T> T unwrap(Result<T> result, String action) {
        if (result == null) {
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(), action + " 响应为空");
        }
        if (!result.isSuccess()) {
            throw new BusinessException(result.getCode(),
                    result.getMessage() != null ? result.getMessage() : action + "失败");
        }
        if (result.getData() == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), action + " 数据不存在");
        }
        return result.getData();
    }
}
