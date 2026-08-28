package com.flash.admin.controller.mdm;

import com.flash.auth.client.constant.PermissionExpressions;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.api.po.mdm.MdmWarehouse;
import com.flash.common.core.result.Result;
import com.flash.admin.service.mdm.MdmSkuService;
import com.flash.admin.service.mdm.MdmWarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MDM 只读内网 RPC：供 WMS/OMS 通过 Feign + Internal Secret 回调（非人工操作入口）
 */
@RestController
@RequestMapping("/admin/mdm")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressions.MDM_READ)
public class MdmInternalRpcController {

    private final MdmSkuService mdmSkuService;
    private final MdmWarehouseService mdmWarehouseService;

    @GetMapping("/skus/{id}")
    public Result<MdmSku> getSkuById(@PathVariable Long id) {
        return Result.success(mdmSkuService.getById(id));
    }

    @GetMapping("/skus/code/{skuCode}")
    public Result<MdmSku> getSkuByCode(@PathVariable String skuCode) {
        return Result.success(mdmSkuService.getByCode(skuCode));
    }

    @GetMapping("/warehouses/{id}")
    public Result<MdmWarehouse> getWarehouseById(@PathVariable Long id) {
        return Result.success(mdmWarehouseService.getById(id));
    }
}
