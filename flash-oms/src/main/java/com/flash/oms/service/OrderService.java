package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.client.WmsClient;
import com.flash.oms.dto.CreateOrderRequest;
import com.flash.oms.dto.CreateOrderResponse;
import com.flash.oms.dto.OrderDetailResponse;
import com.flash.oms.dto.OrderMessage;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.mq.OrderProducer;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.domain.Order;
import com.flash.oms.order.enums.OrderStatus;
import com.flash.oms.order.state.OrderStateFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderProducer orderProducer;
    private final OrderStateFactory orderStateFactory;
    private final WmsClient wmsClient;

    public CreateOrderResponse submitOrder(CreateOrderRequest request) {
        String orderNo = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        OrderMessage message = new OrderMessage(
                orderNo,
                request.getUserId(),
                request.getSkuId(),
                request.getQuantity(),
                BigDecimal.valueOf(29.90 * request.getQuantity()));
        orderProducer.sendCreateOrderMessage(message);
        return new CreateOrderResponse(orderNo, "排队中，订单正在异步处理");
    }

    @Transactional
    public void processOrderMessage(OrderMessage message) {
        Order order = new Order();
        order.setOrderNo(message.getOrderNo());
        order.setUserId(message.getUserId());
        order.setSkuId(message.getSkuId());
        order.setQuantity(message.getQuantity());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setTotalAmount(message.getTotalAmount());
        orderMapper.insert(order);

        wmsClient.deductStock(message.getSkuId(), message.getQuantity());

        OrderContext context = new OrderContext(order, orderStateFactory);
        context.pay();
        context.allocate();
        orderMapper.updateById(order);
        log.info("订单异步处理完成: orderNo={}, status={}", order.getOrderNo(), order.getStatus());
    }

    public OrderDetailResponse getOrder(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在");
        }
        return new OrderDetailResponse(
                order.getOrderNo(),
                order.getUserId(),
                order.getSkuId(),
                order.getQuantity(),
                order.getStatus(),
                order.getTotalAmount());
    }

    public OrderDetailResponse transitionOrder(String orderNo, String action) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在");
        }
        OrderContext context = new OrderContext(order, orderStateFactory);
        switch (action) {
            case "pay" -> context.pay();
            case "allocate" -> context.allocate();
            case "pick" -> context.pick();
            case "pack" -> context.pack();
            case "waitRider" -> context.waitRider();
            case "deliver" -> context.deliver();
            case "sign" -> context.sign();
            case "cancel" -> context.cancel();
            default -> throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "不支持的操作: " + action);
        }
        orderMapper.updateById(order);
        return getOrder(orderNo);
    }
}
