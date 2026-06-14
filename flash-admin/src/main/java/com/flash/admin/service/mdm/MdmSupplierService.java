package com.flash.admin.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmSupplier;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.supplier.MdmSupplierCreateRequest;
import com.flash.admin.dto.mdm.supplier.MdmSupplierPageQuery;
import com.flash.admin.dto.mdm.supplier.MdmSupplierUpdateRequest;
import com.flash.admin.mapper.mdm.MdmSupplierMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class MdmSupplierService {

    private final MdmSupplierMapper mdmSupplierMapper;

    public MdmSupplier create(MdmSupplierCreateRequest request) {
        Long exists = mdmSupplierMapper.selectCount(
                new LambdaQueryWrapper<MdmSupplier>().eq(MdmSupplier::getSupplierCode, request.getSupplierCode()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "供应商编码已存在");
        }
        MdmSupplier supplier = new MdmSupplier();
        supplier.setSupplierCode(request.getSupplierCode());
        supplier.setSupplierName(request.getSupplierName());
        supplier.setLeadTimeDays(request.getLeadTimeDays() != null ? request.getLeadTimeDays() : 3);
        supplier.setContactPhone(request.getContactPhone());
        supplier.setStatus(request.getStatus());
        mdmSupplierMapper.insert(supplier);
        return supplier;
    }

    public MdmSupplier update(Long id, MdmSupplierUpdateRequest request) {
        MdmSupplier supplier = getById(id);
        if (StringUtils.hasText(request.getSupplierName())) {
            supplier.setSupplierName(request.getSupplierName());
        }
        if (request.getLeadTimeDays() != null) {
            supplier.setLeadTimeDays(request.getLeadTimeDays());
        }
        if (request.getContactPhone() != null) {
            supplier.setContactPhone(request.getContactPhone());
        }
        if (request.getStatus() != null) {
            supplier.setStatus(request.getStatus());
        }
        mdmSupplierMapper.updateById(supplier);
        return supplier;
    }

    public void delete(Long id) {
        getById(id);
        mdmSupplierMapper.deleteById(id);
    }

    public MdmSupplier getById(Long id) {
        MdmSupplier supplier = mdmSupplierMapper.selectById(id);
        if (supplier == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return supplier;
    }

    public PageResult<MdmSupplier> page(MdmSupplierPageQuery query) {
        LambdaQueryWrapper<MdmSupplier> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getSupplierCode())) {
            wrapper.eq(MdmSupplier::getSupplierCode, query.getSupplierCode());
        }
        if (query.getStatus() != null) {
            wrapper.eq(MdmSupplier::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(MdmSupplier::getId);
        Page<MdmSupplier> page = mdmSupplierMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
