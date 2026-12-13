package com.flash.wms.service.inventory;

import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.common.core.exception.BusinessException;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.service.support.StockLockSupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StockReleaseServiceTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyCompensatesOwnedRedisIncrementWhenLockedStockIsInsufficient(boolean first) {
        InventoryReserveMapper reserves = mock(InventoryReserveMapper.class);
        InventoryMapper inventory = mock(InventoryMapper.class);
        InventoryFlowService flows = mock(InventoryFlowService.class);
        RedisStockService redis = mock(RedisStockService.class);
        StockLockSupport locks = mock(StockLockSupport.class);
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(locks.withSkuLocks(anyLong(), anyList(), anyLong(), anyLong(), anyString(), any()))
                .thenAnswer(invocation -> invocation.getArgument(5, Supplier.class).get());
        StockReleaseRequest request = new StockReleaseRequest();
        request.setOrderNo("ORD1");
        WmsInventoryReserve reserve = new WmsInventoryReserve();
        reserve.setWarehouseId(1L);
        reserve.setSkuCode("SKU1");
        reserve.setReserveQty(2);
        when(reserves.selectList(any())).thenReturn(List.of(reserve));
        when(redis.batchIncrAvailable(eq(1L), eq("ORD1"), anyList())).thenReturn(first);
        WmsInventory stock = new WmsInventory();
        stock.setLockedQty(1);
        when(inventory.selectOne(any())).thenReturn(stock);
        StockReleaseService service = new StockReleaseService(reserves, inventory, flows, redis, locks, manager);
        assertThrows(BusinessException.class, () -> service.release(request));
        verify(manager).rollback(any());
        verify(redis, times(first ? 1 : 0)).batchCompensateRelease(eq(1L), eq("ORD1"), anyList());
        verifyNoInteractions(flows);
    }
}
