package com.flash.wms.job;

import com.flash.wms.service.inventory.InventorySnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 库存日终快照生成定时任务
 */

@Slf4j
@Component
@RequiredArgsConstructor
public class InventorySnapshotJob {

    private final InventorySnapshotService inventorySnapshotService;

    /**
     * 每日凌晨 1 点生成前一日的日终快照
     */
    @Scheduled(cron = "0 0 1 * * ?")
    public void generateSnapshot() {
        // 获取前一日日期
        LocalDate snapshotDate = LocalDate.now().minusDays(1);
        log.info("开始生成库存日终快照: {}", snapshotDate);
        // 调用服务层方法生成日终快照
        inventorySnapshotService.generateDailySnapshot(snapshotDate);
    }
}
