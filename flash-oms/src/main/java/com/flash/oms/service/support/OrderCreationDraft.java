package com.flash.oms.service.support;

import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderItem;
import lombok.Getter;

import java.util.List;

/**
 * 阶段一本地落库草稿（已提交事务），供阶段二无事务 RPC 使用。
 */
@Getter
public class OrderCreationDraft {

    private final OmsOrder order;
    private final List<OmsOrderItem> items;
    private final Long warehouseId;

    public OrderCreationDraft(OmsOrder order, List<OmsOrderItem> items) {
        this.order = order;
        this.items = items;
        this.warehouseId = order.getWarehouseId();
    }
}
