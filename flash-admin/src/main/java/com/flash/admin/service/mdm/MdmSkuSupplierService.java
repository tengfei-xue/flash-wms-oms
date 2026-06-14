package com.flash.admin.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmSkuSupplier;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierCreateRequest;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierPageQuery;
import com.flash.admin.dto.mdm.skusupplier.MdmSkuSupplierUpdateRequest;
import com.flash.admin.mapper.mdm.MdmSkuSupplierMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MdmSkuSupplierService {

    private final MdmSkuSupplierMapper mdmSkuSupplierMapper;

    public MdmSkuSupplier create(MdmSkuSupplierCreateRequest request) {
        Long exists = mdmSkuSupplierMapper.selectCount(
                new LambdaQueryWrapper<MdmSkuSupplier>()
                        .eq(MdmSkuSupplier::getSkuId, request.getSkuId())
                        .eq(MdmSkuSupplier::getSupplierId, request.getSupplierId()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "SKU供应商关系已存在");
        }
        MdmSkuSupplier relation = new MdmSkuSupplier();
        relation.setSkuId(request.getSkuId());
        relation.setSupplierId(request.getSupplierId());
        relation.setIsPrimary(request.getIsPrimary() != null ? request.getIsPrimary() : 1);
        relation.setLeadTimeDays(request.getLeadTimeDays());
        relation.setPurchasePrice(request.getPurchasePrice());
        mdmSkuSupplierMapper.insert(relation);
        return relation;
    }

    public MdmSkuSupplier update(Long id, MdmSkuSupplierUpdateRequest request) {
        MdmSkuSupplier relation = getById(id);
        if (request.getIsPrimary() != null) {
            relation.setIsPrimary(request.getIsPrimary());
        }
        if (request.getLeadTimeDays() != null) {
            relation.setLeadTimeDays(request.getLeadTimeDays());
        }
        if (request.getPurchasePrice() != null) {
            relation.setPurchasePrice(request.getPurchasePrice());
        }
        mdmSkuSupplierMapper.updateById(relation);
        return relation;
    }

    public void delete(Long id) {
        getById(id);
        mdmSkuSupplierMapper.deleteById(id);
    }

    public MdmSkuSupplier getById(Long id) {
        MdmSkuSupplier relation = mdmSkuSupplierMapper.selectById(id);
        if (relation == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return relation;
    }

    public PageResult<MdmSkuSupplier> page(MdmSkuSupplierPageQuery query) {
        LambdaQueryWrapper<MdmSkuSupplier> wrapper = new LambdaQueryWrapper<>();
        if (query.getSkuId() != null) {
            wrapper.eq(MdmSkuSupplier::getSkuId, query.getSkuId());
        }
        if (query.getSupplierId() != null) {
            wrapper.eq(MdmSkuSupplier::getSupplierId, query.getSupplierId());
        }
        wrapper.orderByDesc(MdmSkuSupplier::getId);
        Page<MdmSkuSupplier> page = mdmSkuSupplierMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

    public List<MdmSkuSupplier> listBySkuId(Long skuId) {
        return mdmSkuSupplierMapper.selectList(
                new LambdaQueryWrapper<MdmSkuSupplier>().eq(MdmSkuSupplier::getSkuId, skuId));
    }
}
