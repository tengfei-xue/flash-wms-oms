package com.flash.wms.job;

import com.flash.wms.service.InventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Slf4j
@Component
@RequiredArgsConstructor
public class InventorySnapshotJob {

    private final InventoryService inventoryService;

    /** 每日凌晨 1 点生成前一日日终快照 */
    @Scheduled(cron = "0 0 1 * * ?")
    public void generateSnapshot() {
        LocalDate snapshotDate = LocalDate.now().minusDays(1);
        log.info("开始生成库存日终快照: {}", snapshotDate);
        inventoryService.generateDailySnapshot(snapshotDate);
    }
}
