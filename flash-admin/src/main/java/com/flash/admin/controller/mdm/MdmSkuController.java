package com.flash.admin.controller.mdm;

import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.sku.MdmSkuCreateRequest;
import com.flash.admin.dto.mdm.sku.MdmSkuPageQuery;
import com.flash.admin.dto.mdm.sku.MdmSkuUpdateRequest;
import com.flash.admin.service.mdm.MdmSkuService;
import com.flash.auth.client.constant.PermissionCodes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 *  商品库存规格
 */
@RestController
@RequestMapping("/mdm/skus")
@RequiredArgsConstructor
public class MdmSkuController {

    private final MdmSkuService mdmSkuService;

    /**
     *  创建商品库存规格
     */

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmSku> create(@Valid @RequestBody MdmSkuCreateRequest request) {
        return Result.success(mdmSkuService.create(request));
    }

    /**
     *  更新商品库存规格
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmSku> update(@PathVariable Long id, @RequestBody MdmSkuUpdateRequest request) {
        return Result.success(mdmSkuService.update(id, request));
    }

    /**
     *  删除商品库存规格
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        mdmSkuService.delete(id);
        return Result.success();
    }

    /**
     *  根据id获取商品库存规格
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<MdmSku> get(@PathVariable Long id) {
        return Result.success(mdmSkuService.getById(id));
    }

    /**
     *  根据skuCode获取商品库存规格
     */
    @GetMapping("/code/{skuCode}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<MdmSku> getByCode(@PathVariable String skuCode) {
        return Result.success(mdmSkuService.getByCode(skuCode));
    }

    /**
     *  分页查询商品库存规格
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<PageResult<MdmSku>> page(MdmSkuPageQuery query) {
        return Result.success(mdmSkuService.page(query));
    }
}
