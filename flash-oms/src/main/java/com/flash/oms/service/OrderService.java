package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.entity.MdmSku;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.client.WmsClient;
import com.flash.oms.client.WmsBusinessException;
import com.flash.oms.client.WmsTimeoutException;
import com.flash.oms.client.WmsUnknownException;
import com.flash.oms.dto.CreateOrderRequest;
import com.flash.oms.dto.CreateOrderResponse;
import com.flash.oms.dto.OrderDetailResponse;
import com.flash.oms.dto.OrderItemLineResponse;
import com.flash.oms.dto.OrderMessage;
import com.flash.oms.dto.OrderPageResponse;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.entity.OmsOrderItem;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.MdmSkuMapper;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderItemMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.mq.OrderProducer;
import com.flash.oms.service.support.DeliveryGeoValidator;
import com.flash.oms.service.support.OrderConsumeTransactionService;
import com.flash.oms.service.support.OrderCreationDraft;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final MdmSkuMapper mdmSkuMapper;
    private final OrderProducer orderProducer;
    private final WmsClient wmsClient;
    private final OrderConsumeTransactionService orderConsumeTransactionService;

    /**
     * 提交订单
     */
    public CreateOrderResponse submitOrder(CreateOrderRequest request) {
        // 验证订单配送请求参数信息
        validateDeliveryForSubmit(request);
        if (request.getChannelPayAmount() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "渠道平台实付金额 不能为空，用于渠道实付对账");
        }
        // 生成订单号
        String orderNo = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        // 验证订单项信息
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "items 不能为空");
        }
        // 构建订单消息
        List<OrderMessage.Line> lines = new ArrayList<>();
        for (CreateOrderRequest.Item item : request.getItems()) {
            if (item.getQuantity() <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "数量必须大于 0");
            }
            if (item.getChannelUnitPrice() == null || item.getChannelUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                        "channelUnitPrice 须大于0: " + item.getSkuCode());
            }
            findSkuByCode(item.getSkuCode());
            OrderMessage.Line line = new OrderMessage.Line();
            line.setSkuCode(item.getSkuCode());
            line.setQuantity(item.getQuantity());
            line.setChannelUnitPrice(item.getChannelUnitPrice());
            lines.add(line);
        }

        OrderMessage message = new OrderMessage();
        message.setOrderNo(orderNo);
        message.setUserId(request.getUserId());
        message.setWarehouseId(request.getWarehouseId() != null ? request.getWarehouseId() : 1L);
        message.setChannelCode(request.getChannelCode() != null ? request.getChannelCode() : "SELF");
        message.setPlatformOrderNo(request.getPlatformOrderNo());
        message.setLines(lines);
        message.setDiscountAmount(nvl(request.getDiscountAmount()));
        message.setDeliveryFee(nvl(request.getDeliveryFee()));
        message.setChannelPayAmount(request.getChannelPayAmount());
        message.setChannelOrderTime(request.getChannelOrderTime() != null ? request.getChannelOrderTime() : LocalDateTime.now());
        message.setExpectDeliveryTime(request.getExpectDeliveryTime());
        message.setRemark(request.getRemark());
        message.setReceiverName(request.getReceiverName());
        message.setReceiverPhone(request.getReceiverPhone());
        message.setReceiverProvince(request.getReceiverProvince());
        message.setReceiverCity(request.getReceiverCity());
        message.setReceiverDistrict(request.getReceiverDistrict());
        message.setReceiverAddress(request.getReceiverAddress());
        message.setReceiverLng(request.getReceiverLng());
        message.setReceiverLat(request.getReceiverLat());

        orderProducer.sendCreateOrderMessage(message);
        return new CreateOrderResponse(orderNo, "订单已受理，等待异步落库");
    }

    /**
     * 三阶段下单编排：阶段一短事务落库 → 阶段二无事务 WMS 预占 → 阶段三短事务收尾。
     */
    public void processOrderMessage(OrderMessage message) {
        if (message.getLines() == null || message.getLines().isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "订单行信息不能为空");
        }
        // 验证订单配送请求参数信息
        validateDeliveryForConsume(message);
        // 验证渠道价格快照
        validateChannelPriceSnapshot(message);

        OrderCreationDraft draft;
        try {
            // 阶段一：短事务落库,用于执行DB插入四表
            draft = orderConsumeTransactionService.phase1PersistOrder(message);
        } catch (OrderConsumeTransactionService.DuplicateOrderException dup) {
            // 如果出现重复订单，则进行幂等处理
            handleExistingOnConsume(dup.getExisting());
            return;
        }
        // 阶段二：无事务 WMS 预占 → 阶段三短事务收尾
        executeReserveAndFinalize(draft);
    }

    /**
     * 处理消费订单过程中的幂等情况
     */
    private void handleExistingOnConsume(OmsOrder existing) {
        // 情况1：订单已终态（已取消/已签收）→ 跳过
        if (existing.getStatus() == OrderStatus.CANCELLED || existing.getStatus() == OrderStatus.SIGNED) {
            log.info("[幂等跳过] 订单号 {} 已终态 {}", existing.getOrderNo(), existing.getStatus());
            return;
        }
        // 情况2：WMS异常态 → 尝试二次预占
        if (existing.getStatus() == OrderStatus.WMS_EXCEPTIONAL) {
            retryReserveForExceptionalOrder(existing);
            return;
        }
        // 情况3：待支付态 → 可能是孤儿预占，需要恢复
        if (existing.getStatus() == OrderStatus.PENDING_PAYMENT) {
            resumeOrphanReserve(existing);
            return;
        }
        log.info("[幂等跳过] 订单号 {} 已存在，状态={}", existing.getOrderNo(), existing.getStatus());
    }

    /**
     * 治愈「阶段二预占已成功、阶段三未执行」的孤儿预占：凭 orderNo 幂等再次 reserve。
     */
    private void resumeOrphanReserve(OmsOrder existing) {
        List<OmsOrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OmsOrderItem>().eq(OmsOrderItem::getOrderNo, existing.getOrderNo()));
        if (items.isEmpty()) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(),
                    "[孤儿预占恢复] 订单号 " + existing.getOrderNo() + " 无明细");
        }
        log.info("[孤儿预占恢复] 订单号 {} 状态=PENDING_PAYMENT，携带相同 orderNo 二次预占", existing.getOrderNo());
        try {
            // 调用WMS进行库存预占
            reserveInventory(existing.getWarehouseId(), existing.getOrderNo(), existing.getId(), items);
            log.info("[孤儿预占恢复] 订单号 {} WMS 幂等预占确认成功", existing.getOrderNo());
        } catch (WmsBusinessException e) {
            // 阶段三：短事务收尾，取消订单
            orderConsumeTransactionService.phase3CancelAfterReserveFailure(existing.getOrderNo(), e.getMessage());
        } catch (WmsTimeoutException | WmsUnknownException e) {
            // 阶段三：短事务收尾，标记订单为WMS异常态
            orderConsumeTransactionService.phase3MarkWmsExceptional(existing.getOrderNo(), e.getMessage());
        }
    }

    /**
     * 对WMS库存对账恢复的订单进行二次预占
     */
    private void retryReserveForExceptionalOrder(OmsOrder existing) {
        List<OmsOrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OmsOrderItem>().eq(OmsOrderItem::getOrderNo, existing.getOrderNo()));
        if (items.isEmpty()) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(),
                    "[WMS对账恢复] 订单号 " + existing.getOrderNo() + " 无明细，无法二次预占");
        }
        log.info("[WMS对账恢复] 订单号 {} 处于异常态，触发二次预占确认", existing.getOrderNo());
        try {
            // 调用WMS进行库存预占
            reserveInventory(existing.getWarehouseId(), existing.getOrderNo(), existing.getId(), items);
            // 阶段三：短事务收尾，恢复订单待支付状态
            orderConsumeTransactionService.phase3RecoverAfterRetrySuccess(existing.getOrderNo());
            log.info("[WMS对账恢复] 订单号 {} 二次预占成功，已恢复待支付", existing.getOrderNo());
        } catch (WmsBusinessException e) {
            log.warn("[WMS对账恢复] 订单号 {} 二次预占业务失败: {}", existing.getOrderNo(), e.getMessage());
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "二次预占失败: " + e.getMessage());
        } catch (WmsTimeoutException | WmsUnknownException e) {
            // 阶段三：短事务收尾，标记订单为WMS异常态
            orderConsumeTransactionService.phase3AppendExceptionalRemark(existing.getOrderNo(), e.getMessage());
            log.error("[WMS对账恢复] 订单号 {} 二次预占仍未知: {}", existing.getOrderNo(), e.getMessage());
        }
    }

    /**
     * 阶段二：无事务 WMS 预占 → 阶段三短事务收尾
     */
    private void executeReserveAndFinalize(OrderCreationDraft draft) {
        OmsOrder order = draft.getOrder();
        try {
            // 调用WMS进行库存预占
            reserveInventory(draft.getWarehouseId(), order.getOrderNo(), order.getId(), draft.getItems());
            log.info("[WMS预占成功] 订单号 {} 库存预占完成，保持待支付", order.getOrderNo());
        } catch (WmsBusinessException e) {
            // 阶段三：短事务收尾
            orderConsumeTransactionService.phase3CancelAfterReserveFailure(order.getOrderNo(), e.getMessage());
            log.warn("[WMS预占业务失败] 订单号 {} 已自动取消: {}", order.getOrderNo(), e.getMessage());
        } catch (WmsTimeoutException | WmsUnknownException e) {
            orderConsumeTransactionService.phase3MarkWmsExceptional(order.getOrderNo(), e.getMessage());
            log.error("[WMS预占未知] 订单号 {} 已进入异常态: {}", order.getOrderNo(), e.getMessage());
        }
    }

    /**
     * 调用WMS进行库存预占
     */
    private void reserveInventory(Long warehouseId, String orderNo, Long orderId, List<OmsOrderItem> items) {
        List<WmsClient.ReserveLine> reserveLines = items.stream()
                .map(i -> new WmsClient.ReserveLine(i.getSkuCode(), i.getQuantity(), i.getId()))
                .collect(Collectors.toList());
        wmsClient.reserveBatch(warehouseId, orderNo, orderId, reserveLines);
    }

    /**
     * 验证为提交订单准备的配送信息
     */
    private void validateDeliveryForSubmit(CreateOrderRequest request) {
        requireText(request.getReceiverName(), "receiverName");
        requireText(request.getReceiverPhone(), "receiverPhone");
        requireText(request.getReceiverProvince(), "receiverProvince");
        requireText(request.getReceiverCity(), "receiverCity");
        requireText(request.getReceiverDistrict(), "receiverDistrict");
        requireText(request.getReceiverAddress(), "receiverAddress");
        DeliveryGeoValidator.validate(request.getReceiverLng(), request.getReceiverLat());
    }

    /**
     * 验证为消费订单准备的配送信息
     */
    private void validateDeliveryForConsume(OrderMessage message) {
        requireText(message.getReceiverName(), "receiverName");
        requireText(message.getReceiverPhone(), "receiverPhone");
        requireText(message.getReceiverProvince(), "receiverProvince");
        requireText(message.getReceiverCity(), "receiverCity");
        requireText(message.getReceiverDistrict(), "receiverDistrict");
        requireText(message.getReceiverAddress(), "receiverAddress");
        // 验证配送地址的经纬度
        DeliveryGeoValidator.validate(message.getReceiverLng(), message.getReceiverLat());
    }

    /**
     * 验证字段不能为空
     */
    private void validateChannelPriceSnapshot(OrderMessage message) {
        for (OrderMessage.Line line : message.getLines()) {
            if (line.getChannelUnitPrice() == null || line.getChannelUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                        "渠道行成交价快照 channelUnitPrice 须大于0: " + line.getSkuCode());
            }
        }
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), field + " 不能为空");
        }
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
                order.getPayAmount(),
                order.getDiscountAmount(),
                order.getDeliveryFee(),
                order.getItemCount(),
                order.getTotalQty(),
                items);
    }

    public OrderPageResponse pageOrders(int pageNum, int pageSize, String status, Long warehouseId, String channelCode) {
        Page<OmsOrder> page = new Page<>(pageNum, Math.min(pageSize, 200));
        LambdaQueryWrapper<OmsOrder> wrapper = new LambdaQueryWrapper<>();
        if (warehouseId != null) {
            wrapper.eq(OmsOrder::getWarehouseId, warehouseId);
        }
        if (channelCode != null && !channelCode.isBlank()) {
            wrapper.eq(OmsOrder::getChannelCode, channelCode);
        }
        if (status != null && !status.isBlank()) {
            try {
                wrapper.eq(OmsOrder::getOrderStatus, OrderStatus.valueOf(status));
            } catch (IllegalArgumentException e) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "非法订单状态: " + status);
            }
        }
        wrapper.orderByDesc(OmsOrder::getId);
        IPage<OmsOrder> result = orderMapper.selectPage(page, wrapper);
        List<OrderPageResponse.OrderSummary> records = result.getRecords().stream()
                .map(o -> new OrderPageResponse.OrderSummary(
                        o.getOrderNo(),
                        o.getChannelCode(),
                        o.getPlatformOrderNo(),
                        o.getWarehouseId(),
                        o.getUserId(),
                        o.getStatus() != null ? o.getStatus().name() : null,
                        o.getPayStatus()))
                .collect(Collectors.toList());
        return new OrderPageResponse(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    private OmsOrder findByOrderNo(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在");
        }
        return order;
    }

    private MdmSku findSkuByCode(String skuCode) {
        MdmSku sku = mdmSkuMapper.selectOne(
                new LambdaQueryWrapper<MdmSku>().eq(MdmSku::getSkuCode, skuCode));
        if (sku == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "SKU 不存在: " + skuCode);
        }
        return sku;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
