package com.flash.admin.controller.mdm;

import com.flash.common.api.po.mdm.MdmSkuSupplier;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierCreateRequest;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierPageQuery;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierUpdateRequest;
import com.flash.admin.service.mdm.MdmSkuSupplierService;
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

import java.util.List;

/**
 * Sku供应商管理
 */
@RestController
@RequestMapping("/mdm/sku-suppliers")
@RequiredArgsConstructor
public class MdmSkuSupplierController {

    private final MdmSkuSupplierService mdmSkuSupplierService;

    /**
     * 创建Sku供应商
     */
    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmSkuSupplier> create(@Valid @RequestBody MdmSkuSupplierCreateRequest request) {
        return Result.success(mdmSkuSupplierService.create(request));
    }

    /**
     * 更新Sku供应商
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmSkuSupplier> update(@PathVariable Long id, @RequestBody MdmSkuSupplierUpdateRequest request) {
        return Result.success(mdmSkuSupplierService.update(id, request));
    }

    /**
     * 删除Sku供应商
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        mdmSkuSupplierService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取Sku供应商
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<MdmSkuSupplier> get(@PathVariable Long id) {
        return Result.success(mdmSkuSupplierService.getById(id));
    }

    /**
     * 分页查询Sku供应商
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<PageResult<MdmSkuSupplier>> page(MdmSkuSupplierPageQuery query) {
        return Result.success(mdmSkuSupplierService.page(query));
    }

    /**
     * 根据Sku ID获取Sku供应商列表
     */
    @GetMapping("/by-sku/{skuId}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<List<MdmSkuSupplier>> listBySku(@PathVariable Long skuId) {
        return Result.success(mdmSkuSupplierService.listBySkuId(skuId));
    }
}
