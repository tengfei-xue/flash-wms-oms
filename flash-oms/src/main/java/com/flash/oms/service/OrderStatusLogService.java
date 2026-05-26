package com.flash.oms.service;

import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderStatusLog;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderStatusLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OrderStatusLogService {

    private final OrderStatusLogMapper orderStatusLogMapper;

    public void logTransition(OmsOrder order, OrderStatus from, OrderStatus to, String eventCode) {
        OmsOrderStatusLog log = new OmsOrderStatusLog();
        log.setOrderId(order.getId());
        log.setOrderNo(order.getOrderNo());
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setEventCode(eventCode);
        log.setOperatorId(0L);
        log.setOperatorType("SYSTEM");
        orderStatusLogMapper.insert(log);
    }
}
