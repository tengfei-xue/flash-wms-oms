package com.flash.oms.order.state;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.impl.AllocatingState;
import com.flash.oms.order.state.impl.CancelledState;
import com.flash.oms.order.state.impl.DeliveringState;
import com.flash.oms.order.state.impl.PackedState;
import com.flash.oms.order.state.impl.PaidState;
import com.flash.oms.order.state.impl.PendingPaymentState;
import com.flash.oms.order.state.impl.PickingState;
import com.flash.oms.order.state.impl.SignedState;
import com.flash.oms.order.state.impl.WaitingRiderState;
import com.flash.oms.order.state.impl.DeliverExceptionalState;
import com.flash.oms.order.state.impl.DeliverProcessingState;
import com.flash.oms.order.state.impl.WmsExceptionalState;
import com.flash.oms.order.state.impl.WmsProcessingState;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 *  订单状态工厂
 */
@Component
public class OrderStateFactory {

    /**
     * 状态对象集合
     */
    private static final Map<OrderStatus, OrderState> STATE_MAP = new EnumMap<>(OrderStatus.class);

    /**
     * 构造函数
     */
    public OrderStateFactory(
            PendingPaymentState pendingPaymentState,
            PaidState paidState,
            AllocatingState allocatingState,
            PickingState pickingState,
            PackedState packedState,
            WaitingRiderState waitingRiderState,
            DeliveringState deliveringState,
            SignedState signedState,
            CancelledState cancelledState,
            WmsProcessingState wmsProcessingState,
            WmsExceptionalState wmsExceptionalState,
            DeliverProcessingState deliverProcessingState,
            DeliverExceptionalState deliverExceptionalState) {
        STATE_MAP.put(OrderStatus.PENDING_PAYMENT, pendingPaymentState);
        STATE_MAP.put(OrderStatus.PAID, paidState);
        STATE_MAP.put(OrderStatus.ALLOCATING, allocatingState);
        STATE_MAP.put(OrderStatus.PICKING, pickingState);
        STATE_MAP.put(OrderStatus.PACKED, packedState);
        STATE_MAP.put(OrderStatus.WAITING_RIDER, waitingRiderState);
        STATE_MAP.put(OrderStatus.DELIVERING, deliveringState);
        STATE_MAP.put(OrderStatus.SIGNED, signedState);
        STATE_MAP.put(OrderStatus.CANCELLED, cancelledState);
        STATE_MAP.put(OrderStatus.WMS_PROCESSING, wmsProcessingState);
        STATE_MAP.put(OrderStatus.WMS_EXCEPTIONAL, wmsExceptionalState);
        STATE_MAP.put(OrderStatus.DELIVER_PROCESSING, deliverProcessingState);
        STATE_MAP.put(OrderStatus.DELIVER_EXCEPTIONAL, deliverExceptionalState);
    }

    /**
     * 根据状态获取状态对象
     */
    public OrderState getState(OrderStatus status) {
        OrderState state = STATE_MAP.get(status);
        if (state == null) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR);
        }
        return state;
    }
}
