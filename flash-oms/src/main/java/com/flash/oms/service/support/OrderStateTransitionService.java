package com.flash.oms.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.state.OrderStateFactory;
import com.flash.oms.service.OrderStatusLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Consumer;

/**
 * 受控状态推进：先内存校验推进，再乐观锁更新，最后写状态日志（同一本地事务，失败整体回滚）。
 */
@Service
@RequiredArgsConstructor
public class OrderStateTransitionService {

    private final OrderMapper orderMapper;
    private final OrderStateFactory orderStateFactory;
    private final OrderStatusLogService orderStatusLogService;
    // 状态推进动作接口
    @FunctionalInterface// 函数式接口，只有一个抽象方法
    public interface TransitionAction {
        // 执行状态推进
        void apply(OrderContext context);
    }

    /**
     * 在独立短事务中完成一次状态推进，保证“日志与订单状态”同事务原子提交。
     */
    @Transactional(rollbackFor = Exception.class)
    public OmsOrder transition(String orderNo, OrderStatus expectedFrom, TransitionAction action,
                               String eventCode, String remark, Consumer<OmsOrder> enricher) {
        OmsOrder order = loadOrder(orderNo);
        if (expectedFrom != null && order.getStatus() != expectedFrom) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(),
                    "订单状态已变化，拒绝推进: 期望=" + expectedFrom + " 实际=" + order.getStatus());
        }

        OrderContext context = new OrderContext(order, orderStateFactory);
        OrderStatus from = order.getStatus();
        // 执行状态推进
        action.apply(context);
        // 如果有 enricher，则调用 enricher用来更新订单，比如设置支付时间
        if (enricher != null) {
            enricher.accept(order);
        }
        int updated = orderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(),
                    "订单并发冲突，状态未更新，已回滚: event=" + eventCode);
        }
        orderStatusLogService.logTransition(order, from, order.getStatus(), eventCode, remark);
        return order;
    }

    /**
     * 强制从指定状态推进（用于 WMS 异常恢复等特殊场景）。
     */
    @Transactional(rollbackFor = Exception.class)
    public OmsOrder transitionFrom(String orderNo, OrderStatus expectedFrom, OrderStatus target,
                                   String eventCode, String remark, Consumer<OmsOrder> enricher) {
        // 首先根据订单号查询订单
        OmsOrder order = loadOrder(orderNo);
        if (order.getStatus() != expectedFrom) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "恢复推进状态不匹配: 期望=" + expectedFrom + " 实际=" + order.getStatus());
        }
        OrderStatus from = order.getStatus();
        order.setStatus(target);
        // 如果有 enricher，则调用 enricher用来更新订单
        if (enricher != null) {
            enricher.accept(order);
        }
        int updated = orderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "异常恢复时并发冲突: " + eventCode);
        }
        orderStatusLogService.logTransition(order, from, target, eventCode, remark);
        return order;
    }

    /**
     *  根据订单号查询订单
     * @param orderNo
     * @return
     */
    private OmsOrder loadOrder(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>()
                        .eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在: " + orderNo);
        }
        return order;
    }

}
