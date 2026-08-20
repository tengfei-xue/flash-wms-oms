package com.flash.wms.service.inventory;

import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.mapper.InventoryFlowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryFlowService {

    private final InventoryFlowMapper inventoryFlowMapper;



    /**
     * 记录库存变化；operatorId 为空时按 0 写入
     */
    public void record(WmsInventory before, WmsInventory after, String bizType, String bizNo,
                       int changePhysical, int changeLocked, int changeAvailable, String remark,
                       Long operatorId) {
        WmsInventoryFlow flow = new WmsInventoryFlow();
        // 流水号，使用 UUID
        flow.setFlowNo("FL" + UUID.randomUUID().toString().replace("-", "").substring(0, 18).toUpperCase());
        flow.setWarehouseId(before.getWarehouseId());
        flow.setSkuId(before.getSkuId());
        flow.setSkuCode(before.getSkuCode());
        flow.setBizType(bizType);
        flow.setBizNo(bizNo);
        flow.setChangePhysical(changePhysical);
        flow.setChangeLocked(changeLocked);
        flow.setChangeAvailable(changeAvailable);
        flow.setBeforePhysical(before.getPhysicalQty());
        flow.setAfterPhysical(after.getPhysicalQty());
        flow.setBeforeLocked(before.getLockedQty());
        flow.setAfterLocked(after.getLockedQty());
        flow.setBeforeAvailable(before.getAvailableQty());
        flow.setAfterAvailable(after.getAvailableQty());
        flow.setRemark(remark);
        // 调用方应已通过 OperatorSupport.resolve；此处仅兜底 null → 0（系统）
        flow.setOperatorId(operatorId != null ? operatorId : 0L);
        inventoryFlowMapper.insert(flow);
    }
}
