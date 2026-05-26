package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.client.WmsClient;
import com.flash.oms.dto.CreateOrderRequest;
import com.flash.oms.dto.CreateOrderResponse;
import com.flash.oms.dto.OrderDetailResponse;
import com.flash.oms.dto.OrderItemLineResponse;
import com.flash.oms.dto.OrderMessage;
import com.flash.oms.mapper.MdmSkuMapper;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderItemMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.common.entity.MdmSku;
import com.flash.oms.mq.OrderProducer;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.entity.OmsOrderItem;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.OrderStateFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderDeliveryMapper orderDeliveryMapper;
    private final MdmSkuMapper mdmSkuMapper;
    private final OrderProducer orderProducer;
    private final OrderStateFactory orderStateFactory;
    private final OrderStatusLogService orderStatusLogService;
    private final WmsClient wmsClient;

    public CreateOrderResponse submitOrder(CreateOrderRequest request) {
        MdmSku sku = findSkuByCode(request.getSkuCode());
        String orderNo = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        BigDecimal unitPrice = sku.getSalePrice();
        BigDecimal totalAmount = unitPrice.multiply(BigDecimal.valueOf(request.getQuantity()));

        OrderMessage message = new OrderMessage(
                orderNo,
                request.getUserId(),
                request.getWarehouseId(),
                request.getChannelCode(),
                request.getPlatformOrderNo(),
                sku.getId(),
                sku.getSkuCode(),
                request.getQuantity(),
                totalAmount,
                request.getReceiverName(),
                request.getReceiverPhone(),
                request.getReceiverAddress());
        orderProducer.sendCreateOrderMessage(message);
        return new CreateOrderResponse(orderNo, "????????????");
    }

    @Transactional
    public void processOrderMessage(OrderMessage message) {
        MdmSku sku = findSkuByCode(message.getSkuCode());
        BigDecimal unitPrice = sku.getSalePrice();
        BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(message.getQuantity()));

        OmsOrder order = new OmsOrder();
        order.setOrderNo(message.getOrderNo());
        order.setChannelCode(message.getChannelCode());
        order.setPlatformOrderNo(message.getPlatformOrderNo());
        order.setWarehouseId(message.getWarehouseId());
        order.setUserId(message.getUserId());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setPayStatus(0);
        order.setTotalAmount(message.getTotalAmount());
        order.setPayAmount(BigDecimal.ZERO);
        order.setItemCount(1);
        order.setTotalQty(message.getQuantity());
        orderMapper.insert(order);

        OmsOrderItem item = new OmsOrderItem();
        item.setOrderId(order.getId());
        item.setOrderNo(order.getOrderNo());
        item.setLineNo(1);
        item.setSkuId(sku.getId());
        item.setSkuCode(sku.getSkuCode());
        item.setSkuName(sku.getSkuName());
        item.setUnitPrice(unitPrice);
        item.setQuantity(message.getQuantity());
        item.setLineAmount(lineAmount);
        item.setItemStatus("NORMAL");
        orderItemMapper.insert(item);

        OmsOrderDelivery delivery = new OmsOrderDelivery();
        delivery.setOrderId(order.getId());
        delivery.setOrderNo(order.getOrderNo());
        delivery.setReceiverName(message.getReceiverName());
        delivery.setReceiverPhone(message.getReceiverPhone());
        delivery.setReceiverAddress(message.getReceiverAddress());
        delivery.setDeliveryStatus("WAIT_RIDER");
        orderDeliveryMapper.insert(delivery);

        orderStatusLogService.logTransition(order, null, OrderStatus.PENDING_PAYMENT, "CREATE");

        wmsClient.reserveStock(
                message.getWarehouseId(),
                message.getSkuCode(),
                message.getQuantity(),
                order.getOrderNo(),
                order.getId(),
                item.getId());

        OrderContext context = new OrderContext(order, orderStateFactory, orderStatusLogService);
        context.pay();
        order.setPayStatus(1);
        order.setPayAmount(order.getTotalAmount());
        context.allocate();
        orderMapper.updateById(order);

        log.info("????????: orderNo={}, status={}", order.getOrderNo(), order.getStatus());
    }

    public OrderDetailResponse getOrder(String orderNo) {
        OmsOrder order = findByOrderNo(orderNo);
        List<OrderItemLineResponse> items = orderItemMapper.selectList(
                        new LambdaQueryWrapper<OmsOrderItem>().eq(OmsOrderItem::getOrderNo, orderNo))
                .stream()
                .map(i -> new OrderItemLineResponse(
                        i.getLineNo(), i.getSkuCode(), i.getSkuName(),
                        i.getQuantity(), i.getUnitPrice(), i.getLineAmount()))
                .collect(Collectors.toList());

        return new OrderDetailResponse(
                order.getOrderNo(),
                order.getChannelCode(),
                order.getPlatformOrderNo(),
                order.getWarehouseId(),
                order.getUserId(),
                order.getStatus(),
                order.getPayStatus(),
                order.getTotalAmount(),
                items);
    }

    public OrderDetailResponse transitionOrder(String orderNo, String action) {
        OmsOrder order = findByOrderNo(orderNo);
        OrderContext context = new OrderContext(order, orderStateFactory, orderStatusLogService);
        switch (action) {
            case "pay" -> context.pay();
            case "allocate" -> context.allocate();
            case "pick" -> context.pick();
            case "pack" -> context.pack();
            case "waitRider" -> context.waitRider();
            case "deliver" -> context.deliver();
            case "sign" -> context.sign();
            case "cancel" -> context.cancel();
            default -> throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "??????: " + action);
        }
        orderMapper.updateById(order);
        return getOrder(orderNo);
    }

    private OmsOrder findByOrderNo(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "?????");
        }
        return order;
    }

    private MdmSku findSkuByCode(String skuCode) {
        MdmSku sku = mdmSkuMapper.selectOne(
                new LambdaQueryWrapper<MdmSku>().eq(MdmSku::getSkuCode, skuCode));
        if (sku == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "SKU ???: " + skuCode);
        }
        return sku;
    }
}
