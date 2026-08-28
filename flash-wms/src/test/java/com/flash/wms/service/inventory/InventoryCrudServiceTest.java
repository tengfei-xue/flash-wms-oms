package com.flash.wms.service.inventory;

import com.flash.common.core.exception.BusinessException;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.service.support.MdmRpcSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 建账删除守卫与 physical_qty 引用校验
 */
@ExtendWith(MockitoExtension.class)
class InventoryCrudServiceTest {

    @Mock
    private InventoryMapper inventoryMapper;
    @Mock
    private MdmRpcSupport mdmRpcSupport;
    @Mock
    private RedisStockService redisStockService;

    @InjectMocks
    private InventoryCrudService inventoryCrudService;

    /** physical>0 时禁止删除 */
    @Test
    void delete_physicalPositive_throwsBusinessException() {
        WmsInventory inv = new WmsInventory();
        inv.setId(1L);
        inv.setWarehouseId(1L);
        inv.setSkuCode("SKU001");
        inv.setPhysicalQty(10);
        inv.setAvailableQty(10);
        inv.setLockedQty(0);
        when(inventoryMapper.selectById(1L)).thenReturn(inv);

        assertThrows(BusinessException.class, () -> inventoryCrudService.delete(1L));
        verify(redisStockService, never()).deleteStockKey(any(), any());
        verify(inventoryMapper, never()).deleteById(any());
    }

    /** 三账均为 0：清理 Redis key 后删 DB 行 */
    @Test
    void delete_allZero_deletesRedisKeyAndDbRow() {
        WmsInventory inv = new WmsInventory();
        inv.setId(1L);
        inv.setWarehouseId(1L);
        inv.setSkuCode("SKU001");
        inv.setPhysicalQty(0);
        inv.setAvailableQty(0);
        inv.setLockedQty(0);
        when(inventoryMapper.selectById(1L)).thenReturn(inv);

        inventoryCrudService.delete(1L);

        verify(redisStockService).deleteStockKey(1L, "SKU001");
        verify(inventoryMapper).deleteById(1L);
    }

    /** hasAvailableStockBySkuId：mapper count>0 则视为仍有实物库存 */
    @Test
    void hasAvailableStockBySkuId_countPositive_returnsTrue() {
        when(inventoryMapper.selectCount(any())).thenReturn(1L);

        assertTrue(inventoryCrudService.hasAvailableStockBySkuId(10L));
        verify(inventoryMapper).selectCount(any());
    }

    /** count=0 返回 false（Admin 可继续删 SKU） */
    @Test
    void hasAvailableStockBySkuId_countZero_returnsFalse() {
        when(inventoryMapper.selectCount(any())).thenReturn(0L);

        assertFalse(inventoryCrudService.hasAvailableStockBySkuId(10L));
    }
}
