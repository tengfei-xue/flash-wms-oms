package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.api.dto.common.PageResult;
import com.flash.wms.dto.InventoryFlowPageQuery;
import com.flash.wms.dto.InventoryReservePageQuery;
import com.flash.wms.dto.InventorySnapshotPageQuery;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.entity.WmsInventorySnapshot;
import com.flash.wms.mapper.InventoryFlowMapper;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.mapper.InventorySnapshotMapper;
import com.flash.wms.service.support.MdmRpcSupport;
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
    private final MdmRpcSupport mdmRpcSupport;
    private final RedisStockService redisStockService;
    private final InventorySnapshotService inventorySnapshotService;

    public List<InventoryStatsResponse> listStats() {
        return inventoryMapper.selectList(new LambdaQueryWrapper<>()).stream()
                .map(inv -> {
                    String skuName = inv.getSkuCode();
                    try {
                        MdmSku sku = mdmRpcSupport.requireSkuById(inv.getSkuId());
                        skuName = sku.getSkuName();
                    } catch (BusinessException ignored) {
                        // SKU 主数据不可用时降级展示 skuCode
                    }
                    // 根据仓库和 SKU ID 加载每日销售量
                    double velocity = inventorySnapshotService.loadDailySalesVelocity(inv.getWarehouseId(), inv.getSkuId());
                    return new InventoryStatsResponse(
                            inv.getWarehouseId(),
                            inv.getSkuCode(),
                            skuName,
                            inv.getPhysicalQty(),
                            inv.getLockedQty(),
                            inv.getAvailableQty(),
                            redisStockService.getRedisAvailable(inv.getWarehouseId(), inv.getSkuCode()),
                            velocity,
                            inv.getSafetyStock() == null ? 0 : inv.getSafetyStock());
                })
                .collect(Collectors.toList());
    }

    public List<WmsInventoryReserve> listReserveByOrderNo(String orderNo) {
        return inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>().eq(WmsInventoryReserve::getOrderNo, orderNo));
    }

    public PageResult<WmsInventoryReserve> pageReserve(InventoryReservePageQuery query) {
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
        if (query.getFromTime() != null) {
            wrapper.ge(WmsInventoryFlow::getCreateTime, query.getFromTime());
        }
        if (query.getToTime() != null) {
            wrapper.le(WmsInventoryFlow::getCreateTime, query.getToTime());
        }
        wrapper.orderByDesc(WmsInventoryFlow::getCreateTime);
        Page<WmsInventoryFlow> page = inventoryFlowMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }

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
        wrapper.orderByDesc(WmsInventorySnapshot::getSnapshotDate);
        Page<WmsInventorySnapshot> page = inventorySnapshotMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
