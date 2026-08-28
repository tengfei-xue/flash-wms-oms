package com.flash.wms.service.inventory;

import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.inventory.StockReserveBatchRequest;
import com.flash.common.core.exception.BusinessException;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 预占幂等：已有 LOCKED 行与请求 qty 不一致须拒绝
 */
@ExtendWith(MockitoExtension.class)
class StockReserveServiceTest {

    @Mock
    private InventoryMapper inventoryMapper;
    @Mock
    private InventoryReserveMapper inventoryReserveMapper;
    @Mock
    private InventoryFlowService inventoryFlowService;
    @Mock
    private RedisStockService redisStockService;

    @InjectMocks
    private StockReserveService stockReserveService;

    /** 幂等命中但数量不一致 → BusinessException，禁止静默成功 */
    @Test
    void batchReserve_lockedQtyMismatch_throwsBusinessException() {
        WmsInventoryReserve existing = new WmsInventoryReserve();
        existing.setSkuCode("SKU001");
        existing.setReserveQty(2);
        existing.setWarehouseId(1L);
        existing.setReserveStatus(ReserveStatus.LOCKED.name());
        when(inventoryReserveMapper.selectList(any())).thenReturn(List.of(existing));

        StockReserveBatchRequest request = new StockReserveBatchRequest();
        request.setWarehouseId(1L);
        request.setOrderNo("ORD-MISMATCH");
        // sort 会原地改列表，须用可变 List
        ReserveLineItem line = new ReserveLineItem();
        line.setSkuCode("SKU001");
        line.setQuantity(5);
        request.setLines(new ArrayList<>(List.of(line)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> stockReserveService.batchReserve(request));
        assertTrue(ex.getMessage().contains("预占幂等行不一致"));
    }
}
