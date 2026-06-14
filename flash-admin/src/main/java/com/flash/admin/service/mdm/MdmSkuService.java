package com.flash.admin.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.sku.MdmSkuCreateRequest;
import com.flash.admin.dto.mdm.sku.MdmSkuPageQuery;
import com.flash.admin.dto.mdm.sku.MdmSkuUpdateRequest;
import com.flash.admin.mapper.mdm.MdmSkuMapper;
import com.flash.common.api.client.rpc.wms.InventoryClient;
import com.flash.common.core.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class MdmSkuService {

    private final MdmSkuMapper mdmSkuMapper;
    private final InventoryClient inventoryClient;

    public MdmSku create(MdmSkuCreateRequest request) {
        // 检查SKU编码是否已存在
        Long exists = mdmSkuMapper.selectCount(
                new LambdaQueryWrapper<MdmSku>().eq(MdmSku::getSkuCode, request.getSkuCode()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "SKU编码已存在");
        }
        MdmSku sku = new MdmSku();
        sku.setSkuCode(request.getSkuCode());
        sku.setSkuName(request.getSkuName());
        sku.setCategoryCode(request.getCategoryCode());
        sku.setUnit(request.getUnit());
        sku.setShelfLifeDays(request.getShelfLifeDays());
        sku.setIsFresh(request.getIsFresh() != null ? request.getIsFresh() : 0);
        sku.setBarCode(request.getBarCode());
        sku.setSalePrice(request.getSalePrice());
        sku.setStatus(request.getStatus());
        mdmSkuMapper.insert(sku);
        return sku;
    }

    public MdmSku update(Long id, MdmSkuUpdateRequest request) {
        MdmSku sku = getById(id);
        if (StringUtils.hasText(request.getSkuName())) {
            sku.setSkuName(request.getSkuName());
        }
        if (request.getCategoryCode() != null) {
            sku.setCategoryCode(request.getCategoryCode());
        }
        if (request.getUnit() != null) {
            sku.setUnit(request.getUnit());
        }
        if (request.getShelfLifeDays() != null) {
            sku.setShelfLifeDays(request.getShelfLifeDays());
        }
        if (request.getIsFresh() != null) {
            sku.setIsFresh(request.getIsFresh());
        }
        if (request.getBarCode() != null) {
            sku.setBarCode(request.getBarCode());
        }
        if (request.getSalePrice() != null) {
            sku.setSalePrice(request.getSalePrice());
        }
        if (request.getStatus() != null) {
            sku.setStatus(request.getStatus());
        }
        mdmSkuMapper.updateById(sku);
        return sku;
    }

    /**
     * 删除 SKU：先经 WMS 内网 RPC 校验是否仍有关联可用库存
     */
    public void delete(Long id) {
        getById(id);
        Result<Boolean> refResult = inventoryClient.checkRef(id);
        if (refResult == null || !refResult.isSuccess()) {
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                    "WMS 库存关联校验失败: " + (refResult != null ? refResult.getMessage() : "响应为空"));
        }
        if (Boolean.TRUE.equals(refResult.getData())) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "该商品在仓库中仍有库存，禁止删除！");
        }
        mdmSkuMapper.deleteById(id);
    }

    public MdmSku getById(Long id) {
        MdmSku sku = mdmSkuMapper.selectById(id);
        if (sku == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return sku;
    }

    public MdmSku getByCode(String skuCode) {
        MdmSku sku = mdmSkuMapper.selectOne(
                new LambdaQueryWrapper<MdmSku>().eq(MdmSku::getSkuCode, skuCode));
        if (sku == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "SKU不存在");
        }
        return sku;
    }

    public PageResult<MdmSku> page(MdmSkuPageQuery query) {
        LambdaQueryWrapper<MdmSku> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getSkuCode())) {
            wrapper.eq(MdmSku::getSkuCode, query.getSkuCode());
        }
        if (StringUtils.hasText(query.getSkuName())) {
            wrapper.like(MdmSku::getSkuName, query.getSkuName());
        }
        if (StringUtils.hasText(query.getCategoryCode())) {
            wrapper.eq(MdmSku::getCategoryCode, query.getCategoryCode());
        }
        if (query.getStatus() != null) {
            wrapper.eq(MdmSku::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(MdmSku::getId);
        Page<MdmSku> page = mdmSkuMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
