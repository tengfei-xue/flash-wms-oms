package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.wms.dto.InventoryCreateRequest;
import com.flash.wms.dto.InventoryPageQuery;
import com.flash.wms.dto.InventoryUpdateRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.service.support.MdmRpcSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 库存主数据 CRUD（禁止通过 PUT 直接改三账）
 */
@Service
@RequiredArgsConstructor
public class InventoryCrudService {

    private final InventoryMapper inventoryMapper;
    private final MdmRpcSupport mdmRpcSupport;
    private final RedisStockService redisStockService;

    @Transactional
    public WmsInventory create(InventoryCreateRequest request) {
        // 校验仓库是否存在
        mdmRpcSupport.requireWarehouseById(request.getWarehouseId());
        // 校验SKU是否存在
        MdmSku sku = mdmRpcSupport.requireSkuByCode(request.getSkuCode());
        // 校验三账平衡
        if (request.getPhysicalQty() != request.getAvailableQty() + request.getLockedQty()) {
            throw new BusinessException(ResultCode.INVENTORY_BALANCE_ERROR.getCode(), "三账不平衡");
        }
        // 校验对应的库存是否已存在
        Long exists = inventoryMapper.selectCount(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, request.getWarehouseId())
                        .eq(WmsInventory::getSkuId, sku.getId()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "该仓库SKU库存已存在");
        }
        // 构建库存对象
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(request.getWarehouseId());
        inventory.setSkuId(sku.getId());
        inventory.setSkuCode(sku.getSkuCode());
        inventory.setPhysicalQty(request.getPhysicalQty());
        inventory.setAvailableQty(request.getAvailableQty());
        inventory.setLockedQty(request.getLockedQty());
        inventory.setSafetyStock(request.getSafetyStock());
        // 插入库存数据
        inventoryMapper.insert(inventory);
        // 同步库存数据到Redis
        redisStockService.syncAvailableToRedis(inventory.getWarehouseId(), inventory.getSkuCode(), inventory.getAvailableQty());
        return inventory;
    }

    public WmsInventory update(Long id, InventoryUpdateRequest request) {
        // 校验该库存是否存在
        WmsInventory inventory = getById(id);
        if (request.getSafetyStock() != null) {
            inventory.setSafetyStock(request.getSafetyStock());
        }
        inventoryMapper.updateById(inventory);
        return inventory;
    }

    /**
     * 删除库存账：仅 physical=available=locked 全为 0 允许删；有实物或锁定则拒绝。
     */
    @Transactional
    public void delete(Long id) {
        // 通过id获取库存对象
        WmsInventory inventory = getById(id);
        int physical = inventory.getPhysicalQty() == null ? 0 : inventory.getPhysicalQty();
        int available = inventory.getAvailableQty() == null ? 0 : inventory.getAvailableQty();
        int locked = inventory.getLockedQty() == null ? 0 : inventory.getLockedQty();
        if (physical != 0 || available != 0 || locked != 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "库存三账非零，禁止删除");
        }
        // 先删除redis缓存再删除数据库
        redisStockService.deleteStockKey(inventory.getWarehouseId(), inventory.getSkuCode());
        inventoryMapper.deleteById(id);
    }

    public WmsInventory getById(Long id) {
        // 校验该库存是否存在
        WmsInventory inventory = inventoryMapper.selectById(id);
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return inventory;
    }

    public WmsInventory query(Long warehouseId, String skuCode) {
        WmsInventory inventory = inventoryMapper.selectOne(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getSkuCode, skuCode));
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "库存记录不存在");
        }
        return inventory;
    }

    public PageResult<WmsInventory> page(InventoryPageQuery query) {
        LambdaQueryWrapper<WmsInventory> wrapper = new LambdaQueryWrapper<>();
        if (query.getWarehouseId() != null) {
            wrapper.eq(WmsInventory::getWarehouseId, query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getSkuCode())) {
            wrapper.eq(WmsInventory::getSkuCode, query.getSkuCode());
        }
        if (Boolean.TRUE.equals(query.getBelowSafety())) {
            wrapper.apply("available_qty < safety_stock");
        }
        wrapper.orderByDesc(WmsInventory::getId);
        Page<WmsInventory> page = inventoryMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

    /**
     * Admin 删 SKU 前校验：是否仍有实物库存（physical_qty > 0，含仅 locked 占用的场景）
     */
    public boolean hasAvailableStockBySkuId(Long skuId) {
        Long count = inventoryMapper.selectCount(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getSkuId, skuId)
                        .gt(WmsInventory::getPhysicalQty, 0));
        return count != null && count > 0;
    }

    /**
     * Admin 删仓库前校验：是否仍有实物库存（physical_qty > 0，含仅 locked 占用的场景）
     */
    public boolean hasAvailableStockByWarehouseId(Long warehouseId) {
        Long count = inventoryMapper.selectCount(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .gt(WmsInventory::getPhysicalQty, 0));
        return count != null && count > 0;
    }
}
