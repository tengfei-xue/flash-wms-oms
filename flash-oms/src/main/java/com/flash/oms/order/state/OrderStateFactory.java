package com.flash.oms.order.state;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.order.enums.OrderStatus;
import com.flash.oms.order.state.impl.AllocatingState;
import com.flash.oms.order.state.impl.CancelledState;
import com.flash.oms.order.state.impl.DeliveringState;
import com.flash.oms.order.state.impl.PackedState;
import com.flash.oms.order.state.impl.PaidState;
import com.flash.oms.order.state.impl.PendingPaymentState;
import com.flash.oms.order.state.impl.PickingState;
import com.flash.oms.order.state.impl.SignedState;
import com.flash.oms.order.state.impl.WaitingRiderState;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

@Component
public class OrderStateFactory {

    private static final Map<OrderStatus, OrderState> STATE_MAP = new EnumMap<>(OrderStatus.class);

    public OrderStateFactory(
            PendingPaymentState pendingPaymentState,
            PaidState paidState,
            AllocatingState allocatingState,
            PickingState pickingState,
            PackedState packedState,
            WaitingRiderState waitingRiderState,
            DeliveringState deliveringState,
            SignedState signedState,
            CancelledState cancelledState) {
        STATE_MAP.put(OrderStatus.PENDING_PAYMENT, pendingPaymentState);
        STATE_MAP.put(OrderStatus.PAID, paidState);
        STATE_MAP.put(OrderStatus.ALLOCATING, allocatingState);
        STATE_MAP.put(OrderStatus.PICKING, pickingState);
        STATE_MAP.put(OrderStatus.PACKED, packedState);
        STATE_MAP.put(OrderStatus.WAITING_RIDER, waitingRiderState);
        STATE_MAP.put(OrderStatus.DELIVERING, deliveringState);
        STATE_MAP.put(OrderStatus.SIGNED, signedState);
        STATE_MAP.put(OrderStatus.CANCELLED, cancelledState);
    }

    public OrderState getState(OrderStatus status) {
        OrderState state = STATE_MAP.get(status);
        if (state == null) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR);
        }
        return state;
    }

    public static OrderState getStateBean(OrderStatus status) {
        OrderState state = STATE_MAP.get(status);
        if (state == null) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR);
        }
        return state;
    }
}
