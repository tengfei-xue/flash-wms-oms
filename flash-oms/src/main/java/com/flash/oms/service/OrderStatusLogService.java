package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.security.OperatorSupport;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderStatusLog;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderStatusLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderStatusLogService {

    private final OrderStatusLogMapper orderStatusLogMapper;
    /**
     * 订单状态流转日志
     */
    public void logTransition(OmsOrder order, OrderStatus from, OrderStatus to, String eventCode, String remark) {
        OmsOrderStatusLog log = new OmsOrderStatusLog();
        log.setOrderId(order.getId());
        log.setOrderNo(order.getOrderNo());
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setEventCode(eventCode);
        log.setRemark(remark);
        log.setOperatorId(OperatorSupport.resolve(null));
        log.setOperatorType(OperatorSupport.resolveType(null));
        orderStatusLogMapper.insert(log);
    }

    /**
     * 按订单号查询状态流转日志
     */
    public List<OmsOrderStatusLog> listByOrderNo(String orderNo) {
        return orderStatusLogMapper.selectList(
                new LambdaQueryWrapper<OmsOrderStatusLog>()
                        .eq(OmsOrderStatusLog::getOrderNo, orderNo)
                        .orderByDesc(OmsOrderStatusLog::getId));
    }
}
