package com.flash.admin.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmWarehouse;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.warehouse.MdmWarehouseCreateRequest;
import com.flash.admin.dto.mdm.warehouse.MdmWarehousePageQuery;
import com.flash.admin.dto.mdm.warehouse.MdmWarehouseUpdateRequest;
import com.flash.admin.mapper.mdm.MdmWarehouseMapper;
import com.flash.common.api.client.rpc.wms.InventoryClient;
import com.flash.common.core.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MdmWarehouseService {

    private final MdmWarehouseMapper mdmWarehouseMapper;
    private final InventoryClient inventoryClient;

    public MdmWarehouse create(MdmWarehouseCreateRequest request) {
        Long exists = mdmWarehouseMapper.selectCount(
                new LambdaQueryWrapper<MdmWarehouse>().eq(MdmWarehouse::getWarehouseCode, request.getWarehouseCode()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "仓库编码已存在");
        }
        MdmWarehouse warehouse = new MdmWarehouse();
        copyCreateToEntity(request, warehouse);
        mdmWarehouseMapper.insert(warehouse);
        return warehouse;
    }

    public MdmWarehouse update(Long id, MdmWarehouseUpdateRequest request) {
        MdmWarehouse warehouse = getById(id);
        if (StringUtils.hasText(request.getWarehouseName())) {
            warehouse.setWarehouseName(request.getWarehouseName());
        }
        if (request.getWarehouseType() != null) {
            warehouse.setWarehouseType(request.getWarehouseType());
        }
        if (request.getProvince() != null) {
            warehouse.setProvince(request.getProvince());
        }
        if (request.getCity() != null) {
            warehouse.setCity(request.getCity());
        }
        if (request.getDistrict() != null) {
            warehouse.setDistrict(request.getDistrict());
        }
        if (request.getAddress() != null) {
            warehouse.setAddress(request.getAddress());
        }
        if (request.getContactName() != null) {
            warehouse.setContactName(request.getContactName());
        }
        if (request.getContactPhone() != null) {
            warehouse.setContactPhone(request.getContactPhone());
        }
        if (request.getStatus() != null) {
            warehouse.setStatus(request.getStatus());
        }
        mdmWarehouseMapper.updateById(warehouse);
        return warehouse;
    }

    /** 删除仓库：先经 WMS 内网 RPC 校验是否仍有关联可用库存 */
    public void delete(Long id) {
        getById(id);
        Result<Boolean> refResult = inventoryClient.checkWarehouseRef(id);
        if (refResult == null || !refResult.isSuccess()) {
            throw new BusinessException(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(),
                    "WMS 库存关联校验失败: " + (refResult != null ? refResult.getMessage() : "响应为空"));
        }
        if (Boolean.TRUE.equals(refResult.getData())) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "该仓库中仍有可用库存，禁止删除！");
        }
        mdmWarehouseMapper.deleteById(id);
    }

    public MdmWarehouse getById(Long id) {
        MdmWarehouse warehouse = mdmWarehouseMapper.selectById(id);
        if (warehouse == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return warehouse;
    }

    public PageResult<MdmWarehouse> page(MdmWarehousePageQuery query) {
        LambdaQueryWrapper<MdmWarehouse> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getWarehouseCode())) {
            wrapper.eq(MdmWarehouse::getWarehouseCode, query.getWarehouseCode());
        }
        if (StringUtils.hasText(query.getCity())) {
            wrapper.eq(MdmWarehouse::getCity, query.getCity());
        }
        if (query.getStatus() != null) {
            wrapper.eq(MdmWarehouse::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(MdmWarehouse::getId);
        Page<MdmWarehouse> page = mdmWarehouseMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

    /** 下拉：仅返回启用仓库 */
    public List<MdmWarehouse> listAllEnabled() {
        return mdmWarehouseMapper.selectList(
                new LambdaQueryWrapper<MdmWarehouse>().eq(MdmWarehouse::getStatus, 1));
    }

    private void copyCreateToEntity(MdmWarehouseCreateRequest request, MdmWarehouse warehouse) {
        warehouse.setWarehouseCode(request.getWarehouseCode());
        warehouse.setWarehouseName(request.getWarehouseName());
        warehouse.setWarehouseType(request.getWarehouseType());
        warehouse.setProvince(request.getProvince());
        warehouse.setCity(request.getCity());
        warehouse.setDistrict(request.getDistrict());
        warehouse.setAddress(request.getAddress());
        warehouse.setContactName(request.getContactName());
        warehouse.setContactPhone(request.getContactPhone());
        warehouse.setStatus(request.getStatus());
    }
}
