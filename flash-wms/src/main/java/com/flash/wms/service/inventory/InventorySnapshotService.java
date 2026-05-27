package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.entity.WmsInventorySnapshot;
import com.flash.wms.enums.FlowBizType;
import com.flash.wms.mapper.InventoryFlowMapper;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventorySnapshotMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 日终快照：销量优先从 OUTBOUND 流水汇总
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventorySnapshotService {

    private final InventoryMapper inventoryMapper;
    private final InventorySnapshotMapper inventorySnapshotMapper;
    private final InventoryFlowMapper inventoryFlowMapper;

    /**
     * 手动生成日终库存快照
     */
    @Transactional
    public void generateDailySnapshot(LocalDate snapshotDate) {
        // 获取所有库存记录
        List<WmsInventory> inventories = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (WmsInventory inv : inventories) {
            // 计算日销量（snapshotDate当日物理库存总和）
            int dailySales = sumOutboundQty(inv.getWarehouseId(), inv.getSkuId(), snapshotDate);
            WmsInventorySnapshot snapshot = new WmsInventorySnapshot();
            snapshot.setSnapshotDate(snapshotDate);
            snapshot.setWarehouseId(inv.getWarehouseId());
            snapshot.setSkuId(inv.getSkuId());
            snapshot.setSkuCode(inv.getSkuCode());
            snapshot.setPhysicalQty(inv.getPhysicalQty());
            snapshot.setAvailableQty(inv.getAvailableQty());
            snapshot.setLockedQty(inv.getLockedQty());
            snapshot.setDailySalesQty(dailySales);
            snapshot.setDailyOutQty(dailySales);
            // 计算周转天数（可用库存除以日销量）
            if (dailySales > 0) {
                snapshot.setTurnoverDays(
                        BigDecimal.valueOf(inv.getAvailableQty())
                                .divide(BigDecimal.valueOf(dailySales), 2, RoundingMode.HALF_UP));
            }
            WmsInventorySnapshot existing = inventorySnapshotMapper.selectOne(
                    new LambdaQueryWrapper<WmsInventorySnapshot>()
                            .eq(WmsInventorySnapshot::getSnapshotDate, snapshotDate)
                            .eq(WmsInventorySnapshot::getWarehouseId, inv.getWarehouseId())
                            .eq(WmsInventorySnapshot::getSkuId, inv.getSkuId()));
            if (existing == null) {
                inventorySnapshotMapper.insert(snapshot);
            } else {
                snapshot.setId(existing.getId());
                inventorySnapshotMapper.updateById(snapshot);
            }
        }
        log.info("日终库存快照完成: date={}, count={}", snapshotDate, inventories.size());
    }

    /**
     * 读取最近快照中的日销量，无则返回 0
     */
    public double loadDailySalesVelocity(Long warehouseId, Long skuId) {
        WmsInventorySnapshot snapshot = inventorySnapshotMapper.selectOne(
                new LambdaQueryWrapper<WmsInventorySnapshot>()
                        .eq(WmsInventorySnapshot::getWarehouseId, warehouseId)
                        .eq(WmsInventorySnapshot::getSkuId, skuId)
                        .orderByDesc(WmsInventorySnapshot::getSnapshotDate)
                        .last("LIMIT 1"));
        if (snapshot != null && snapshot.getDailySalesQty() != null) {
            return snapshot.getDailySalesQty();
        }
        return 0;
    }

    /**
     * 根据仓库、SKU和日期查询出库数量总和
     */
    private int sumOutboundQty(Long warehouseId, Long skuId, LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.atTime(LocalTime.MAX);
        List<WmsInventoryFlow> flows = inventoryFlowMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryFlow>()
                        .eq(WmsInventoryFlow::getWarehouseId, warehouseId)
                        .eq(WmsInventoryFlow::getSkuId, skuId)
                        .eq(WmsInventoryFlow::getBizType, FlowBizType.OUTBOUND.name())
                        .between(WmsInventoryFlow::getCreateTime, start, end));
        return flows.stream()
                .mapToInt(f -> f.getChangePhysical() != null ? Math.abs(f.getChangePhysical()) : 0)
                .sum();
    }
}
