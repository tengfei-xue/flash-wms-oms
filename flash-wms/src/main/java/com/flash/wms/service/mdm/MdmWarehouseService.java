package com.flash.wms.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.entity.MdmWarehouse;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.common.PageResult;
import com.flash.wms.dto.mdm.warehouse.MdmWarehouseCreateRequest;
import com.flash.wms.dto.mdm.warehouse.MdmWarehousePageQuery;
import com.flash.wms.dto.mdm.warehouse.MdmWarehouseUpdateRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.mdm.MdmWarehouseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MdmWarehouseService {

    private final MdmWarehouseMapper mdmWarehouseMapper;
    private final InventoryMapper inventoryMapper;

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

    /** 删除前检查是否仍有库存记录 */
    public void delete(Long id) {
        getById(id);
        Long inventoryCount = inventoryMapper.selectCount(
                new LambdaQueryWrapper<WmsInventory>().eq(WmsInventory::getWarehouseId, id));
        if (inventoryCount > 0) {
            throw new BusinessException(ResultCode.DATA_IN_USE.getCode(), "仓库下存在库存，无法删除");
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
