package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.entity.MdmSku;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.dto.common.PageResult;
import com.flash.wms.dto.inventory.InventoryFlowPageQuery;
import com.flash.wms.dto.inventory.InventorySnapshotPageQuery;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.entity.WmsInventorySnapshot;
import com.flash.wms.mapper.InventoryFlowMapper;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.mapper.InventorySnapshotMapper;
import com.flash.wms.mapper.mdm.MdmSkuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 库存、预占、流水、快照查询
 */
@Service
@RequiredArgsConstructor
public class InventoryQueryService {

    private final InventoryMapper inventoryMapper;
    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryFlowMapper inventoryFlowMapper;
    private final InventorySnapshotMapper inventorySnapshotMapper;
    private final MdmSkuMapper mdmSkuMapper;
    private final RedisStockService redisStockService;
    private final InventorySnapshotService inventorySnapshotService;

    /**
     * 库存统计
     */
    public List<InventoryStatsResponse> listStats() {
        return inventoryMapper.selectList(new LambdaQueryWrapper<>()).stream()
                .map(inv -> {
                    // 获取SKU的名称
                    MdmSku sku = mdmSkuMapper.selectById(inv.getSkuId());
                    String skuName = sku != null ? sku.getSkuName() : inv.getSkuCode();
                    // 获得该SKU当日销量
                    double dailySalesVelocity = inventorySnapshotService.loadDailySalesVelocity(inv.getWarehouseId(), inv.getSkuId());
                    return new InventoryStatsResponse(
                            inv.getWarehouseId(),
                            inv.getSkuCode(),
                            skuName,
                            inv.getPhysicalQty(),
                            inv.getLockedQty(),
                            inv.getAvailableQty(),
                            redisStockService.getRedisAvailable(inv.getWarehouseId(), inv.getSkuCode()),
                            dailySalesVelocity);
                })
                .collect(Collectors.toList());
    }

    /**
     * 根据订单号查询预占库存
     */
    public List<WmsInventoryReserve> listReserveByOrderNo(String orderNo) {
        return inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>().eq(WmsInventoryReserve::getOrderNo, orderNo));
    }

    /**
     * 分页查询预占库存
     */
    public PageResult<WmsInventoryReserve> pageReserve(com.flash.wms.dto.inventory.InventoryReservePageQuery query) {
        LambdaQueryWrapper<WmsInventoryReserve> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getOrderNo())) {
            wrapper.eq(WmsInventoryReserve::getOrderNo, query.getOrderNo());
        }
        if (StringUtils.hasText(query.getReserveStatus())) {
            wrapper.eq(WmsInventoryReserve::getReserveStatus, query.getReserveStatus());
        }
        if (query.getWarehouseId() != null) {
            wrapper.eq(WmsInventoryReserve::getWarehouseId, query.getWarehouseId());
        }
        // 按ID降序排列
        wrapper.orderByDesc(WmsInventoryReserve::getId);
        Page<WmsInventoryReserve> page = inventoryReserveMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

    public PageResult<WmsInventoryFlow> pageFlows(InventoryFlowPageQuery query) {
        LambdaQueryWrapper<WmsInventoryFlow> wrapper = new LambdaQueryWrapper<>();
        if (query.getWarehouseId() != null) {
            wrapper.eq(WmsInventoryFlow::getWarehouseId, query.getWarehouseId());
        }
        if (StringUtils.hasText(query.getSkuCode())) {
            wrapper.eq(WmsInventoryFlow::getSkuCode, query.getSkuCode());
        }
        if (StringUtils.hasText(query.getBizType())) {
            wrapper.eq(WmsInventoryFlow::getBizType, query.getBizType());
        }
        // 按创建时间降序排列
        wrapper.orderByDesc(WmsInventoryFlow::getCreateTime);
        Page<WmsInventoryFlow> page = inventoryFlowMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

    /**
     * 根据流水号查询库存流水
     */
    public WmsInventoryFlow getFlowByNo(String flowNo) {
        return inventoryFlowMapper.selectOne(
                new LambdaQueryWrapper<WmsInventoryFlow>().eq(WmsInventoryFlow::getFlowNo, flowNo));
    }

    public PageResult<WmsInventorySnapshot> pageSnapshots(InventorySnapshotPageQuery query) {
        LambdaQueryWrapper<WmsInventorySnapshot> wrapper = new LambdaQueryWrapper<>();
        if (query.getSnapshotDate() != null) {
            wrapper.eq(WmsInventorySnapshot::getSnapshotDate, query.getSnapshotDate());
        }
        if (query.getWarehouseId() != null) {
            wrapper.eq(WmsInventorySnapshot::getWarehouseId, query.getWarehouseId());
        }
        // 按快照日期降序排列
        wrapper.orderByDesc(WmsInventorySnapshot::getSnapshotDate);
        Page<WmsInventorySnapshot> page = inventorySnapshotMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
