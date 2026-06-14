package com.flash.admin.controller.mdm;

import com.flash.common.api.po.mdm.MdmSupplier;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.supplier.MdmSupplierCreateRequest;
import com.flash.admin.dto.mdm.supplier.MdmSupplierPageQuery;
import com.flash.admin.dto.mdm.supplier.MdmSupplierUpdateRequest;
import com.flash.admin.service.mdm.MdmSupplierService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商管理
 */
@RestController
@RequestMapping("/mdm/suppliers")
@RequiredArgsConstructor
public class MdmSupplierController {

    private final MdmSupplierService mdmSupplierService;

    /**
     * 创建供应商
     */
    @PostMapping
    public Result<MdmSupplier> create(@Valid @RequestBody MdmSupplierCreateRequest request) {
        return Result.success(mdmSupplierService.create(request));
    }

    /**
     * 更新供应商
     */
    @PutMapping("/{id}")
    public Result<MdmSupplier> update(@PathVariable Long id, @RequestBody MdmSupplierUpdateRequest request) {
        return Result.success(mdmSupplierService.update(id, request));
    }

    /**
     * 删除供应商
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mdmSupplierService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取供应商
     */
    @GetMapping("/{id}")
    public Result<MdmSupplier> get(@PathVariable Long id) {
        return Result.success(mdmSupplierService.getById(id));
    }

    /**
     * 分页查询供应商
     */
    @GetMapping
    public Result<PageResult<MdmSupplier>> page(MdmSupplierPageQuery query) {
        return Result.success(mdmSupplierService.page(query));
    }
}
