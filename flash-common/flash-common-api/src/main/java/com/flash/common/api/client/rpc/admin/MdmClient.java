package com.flash.common.api.client.rpc.admin;

import com.flash.common.api.client.config.AuthFeignConfiguration;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.api.po.mdm.MdmWarehouse;
import com.flash.common.core.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 后台主数据只读 RPC（WMS/OMS → flash-admin）
 */
@FeignClient(
        name = "flash-admin",
        contextId = "remoteMdmClient",
        path = "/admin/mdm",
        configuration = AuthFeignConfiguration.class)
public interface MdmClient {

    /** 按 ID 查询 SKU（含状态） */
    @GetMapping("/skus/{id}")
    Result<MdmSku> getSkuById(@PathVariable("id") Long id);

    /** 按编码查询 SKU（含状态） */
    @GetMapping("/skus/code/{skuCode}")
    Result<MdmSku> getSkuByCode(@PathVariable("skuCode") String skuCode);

    /** 按 ID 查询仓库（含状态） */
    @GetMapping("/warehouses/{id}")
    Result<MdmWarehouse> getWarehouseById(@PathVariable("id") Long id);
}
