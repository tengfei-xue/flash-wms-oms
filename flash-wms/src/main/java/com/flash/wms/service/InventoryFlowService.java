package com.flash.wms.service;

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

    public void record(WmsInventory before, WmsInventory after, String bizType, String bizNo,
                       int changePhysical, int changeLocked, int changeAvailable, String remark) {
        WmsInventoryFlow flow = new WmsInventoryFlow();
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
        flow.setOperatorId(0L);
        inventoryFlowMapper.insert(flow);
    }
}
