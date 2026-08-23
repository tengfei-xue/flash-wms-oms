package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.mq.OrderMessage;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.dto.*;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderItem;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderItemMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.mq.OrderProducer;
import com.flash.oms.service.support.DeliveryGeoValidator;
import com.flash.oms.service.support.InventoryRpcSupport;
import com.flash.oms.service.support.OrderConsumeTransactionService;
import com.flash.oms.service.support.OrderCreationDraft;
import com.flash.oms.service.support.ReserveLockResult;
import com.flash.oms.service.support.SkuSnapshotResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    // 幂等键前缀
    private static final String IDEMPOTENT_KEY_PREFIX = "flash:order:idempotent:";
    // 幂等处理中状态
    private static final String IDEMPOTENT_PROCESSING = "PROCESSING";

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderProducer orderProducer;
    private final InventoryRpcSupport inventoryRpcSupport;
    private final OrderConsumeTransactionService orderConsumeTransactionService;
    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 提交订单（Redis 单据级幂等防刷 + 答复幂等）
     */
    public CreateOrderResponse submitOrder(CreateOrderRequest request) {
        // 构建redis幂等键
        String redisKey = IDEMPOTENT_KEY_PREFIX + request.getIdempotentKey();
        // 尝试获取锁
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(redisKey, IDEMPOTENT_PROCESSING, Duration.ofSeconds(30));
        // 如果获取锁失败，则判断是否是幂等处理中
        if (!Boolean.TRUE.equals(acquired)) {
            // 获取幂等处理中状态
            String cached = stringRedisTemplate.opsForValue().get(redisKey);
            if (isCompletedOrderNo(cached)) {
                log.info("[答复幂等] idempotentKey={} 命中已完成订单 orderNo={}", request.getIdempotentKey(), cached);
                return new CreateOrderResponse(cached, "订单已受理（幂等答复）");
            }
            throw new BusinessException(ResultCode.REPEATED_SUBMIT);
        }
        // 获取锁成功，开始处理订单
        try {
            // 首先验证配送信息
            validateDeliveryForSubmit(request);
            // 验证渠道平台实付金额不能为空
            if (request.getChannelPayAmount() == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "渠道平台实付金额 不能为空，用于渠道实付对账");
            }
            String orderNo = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
            if (request.getItems() == null || request.getItems().isEmpty()) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "items 不能为空");
            }
            List<OrderMessage.Line> lines = new ArrayList<>();
            for (CreateOrderRequest.Item item : request.getItems()) {
                if (item.getQuantity() <= 0) {
                    throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "数量必须大于 0");
                }
                if (item.getChannelUnitPrice() == null || item.getChannelUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                            "channelUnitPrice 须大于0: " + item.getSkuCode());
                }
                // 验证skuCode是否存在
                SkuSnapshotResolver.requireSkuCode(item.getSkuCode());
                //组装订单行信息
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
            // 异步发送创建订单消息
            orderProducer.sendCreateOrderMessage(message);
            // 设置幂等键，用于幂等处理
            stringRedisTemplate.opsForValue().set(redisKey, orderNo, Duration.ofDays(1));
            return new CreateOrderResponse(orderNo, "订单已受理，等待异步落库");
        } catch (RuntimeException ex) {
            stringRedisTemplate.delete(redisKey);
            throw ex;
        }
    }

    /**
     * 判断是否是已完成订单号
     */
    private boolean isCompletedOrderNo(String cached) {
        return StringUtils.hasText(cached) && !IDEMPOTENT_PROCESSING.equals(cached);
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
        // 情况2：WMS 占坑/异常态 → 三阶段自愈
        if (existing.getStatus() == OrderStatus.WMS_PROCESSING) {
            resumeOrphanReserve(existing.getOrderNo());
            return;
        }
        if (existing.getStatus() == OrderStatus.WMS_EXCEPTIONAL) {
            retryReserveForExceptionalOrder(existing.getOrderNo());
            return;
        }
        // 情况3：待支付态 → 可能是孤儿预占，需要恢复
        if (existing.getStatus() == OrderStatus.PENDING_PAYMENT) {
            resumeOrphanReserve(existing.getOrderNo());
            return;
        }
        log.info("[幂等跳过] 订单号 {} 已存在，状态={}", existing.getOrderNo(), existing.getStatus());
    }

    /**
     * 孤儿预占恢复：阶段一占坑 → 阶段二无锁 RPC → 阶段三短事务收尾。
     */
    public void resumeOrphanReserve(String orderNo) {
        ReserveLockResult lock = orderConsumeTransactionService.phase1LockOrphanReserve(orderNo);
        if (!lock.proceed()) {
            return;
        }
        log.info("[孤儿预占恢复] 订单号 {} 已占坑 WMS_PROCESSING，开始无锁 RPC", orderNo);
        try {
            // 调用WMS进行库存预占
            reserveInventory(lock.warehouseId(), lock.orderNo(), lock.orderId(), lock.items());
            // 调用三阶段收尾
            orderConsumeTransactionService.phase3CompleteReserveSuccess(orderNo, "WMS_ORPHAN_OK",
                    "[孤儿预占恢复] 订单号 " + orderNo + " WMS 幂等预占确认成功，恢复待支付");
            log.info("[孤儿预占恢复] 订单号 {} 已完成三阶段收尾", orderNo);
        } catch (BusinessException e) { 
            // 处理业务异常
            handleReserveBusinessFailure(orderNo, e);
        } catch (Exception e) {
            // 处理WMS预占结果未知异常
            handleReserveUnknownFailure(orderNo, e);
        }
    }

    /**
     * WMS 异常对账恢复：阶段一占坑 → 阶段二无锁 RPC → 阶段三短事务收尾。
     */
    public void retryReserveForExceptionalOrder(String orderNo) {
        ReserveLockResult lock = orderConsumeTransactionService.phase1LockRetryReserve(orderNo);
        if (!lock.proceed()) {
            return;
        }
        log.info("[WMS对账恢复] 订单号 {} 已占坑 WMS_PROCESSING，开始无锁 RPC", orderNo);
        try {
            reserveInventory(lock.warehouseId(), lock.orderNo(), lock.orderId(), lock.items());
            orderConsumeTransactionService.phase3RecoverAfterRetrySuccess(orderNo);
            log.info("[WMS对账恢复] 订单号 {} 二次预占成功，已恢复待支付", orderNo);
        } catch (BusinessException e) {
            if (isInvokeUnknown(e)) {
                orderConsumeTransactionService.phase3AppendExceptionalRemark(orderNo, e.getMessage());
                log.error("[WMS对账恢复] 订单号 {} 二次预占仍未知: {}", orderNo, e.getMessage());
            } else {
                log.warn("[WMS对账恢复] 订单号 {} 二次预占业务失败: {}", orderNo, e.getMessage());
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "二次预占失败: " + e.getMessage());
            }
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
        } catch (BusinessException e) {
            handleReserveBusinessFailure(order.getOrderNo(), e);
        } catch (Exception e) {
            handleReserveUnknownFailure(order.getOrderNo(), e);
        }
    }

    private void handleReserveBusinessFailure(String orderNo, BusinessException e) {
        if (isInvokeUnknown(e)) {
            handleReserveUnknownFailure(orderNo, e);
            return;
        }
        orderConsumeTransactionService.phase3CancelAfterReserveFailure(orderNo, e.getMessage());
        log.warn("[WMS预占业务失败] 订单号 {} 已自动取消: {}", orderNo, e.getMessage());
    }

    private void handleReserveUnknownFailure(String orderNo, Exception e) {
        String message = e.getMessage() != null ? e.getMessage() : "WMS预占结果未知";
        orderConsumeTransactionService.phase3MarkWmsExceptional(orderNo, message);
        log.error("[WMS预占未知] 订单号 {} 已进入异常态: {}", orderNo, message);
    }

    private boolean isInvokeUnknown(BusinessException e) {
        return e.getCode() == ResultCode.INTERFACE_OUTER_INVOKE_UNKNOWN.getCode();
    }

    /**
     * 库存预占
     */
    private void reserveInventory(Long warehouseId, String orderNo, Long orderId, List<OmsOrderItem> items) {
        List<ReserveLineItem> reserveLines = items.stream()
                .map(i -> {
                    ReserveLineItem line = new ReserveLineItem();
                    line.setSkuCode(i.getSkuCode());
                    line.setQuantity(i.getQuantity());
                    line.setOrderItemId(i.getId());
                    return line;
                })
                .collect(Collectors.toList());
        inventoryRpcSupport.reserveBatch(warehouseId, orderNo, orderId, reserveLines);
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
     * 验证渠道行成交价快照不能为空
     */
    private void validateChannelPriceSnapshot(OrderMessage message) {
        for (OrderMessage.Line line : message.getLines()) {
            if (line.getChannelUnitPrice() == null || line.getChannelUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                        "渠道行成交价快照 channelUnitPrice 须大于0: " + line.getSkuCode());
            }
        }
    }

    /**
     * 验证字段不能为空
     */
    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), field + " 不能为空");
        }
    }

    /**
     * 订单详情（Feign / RPC 强类型契约，供 WMS / AI 等跨服务调用）
     */
    public com.flash.common.api.dto.order.OrderDetailResponse getOrderDetail(String orderNo) {
        OmsOrder order = findByOrderNo(orderNo);
        Integer statusCode = order.getStatus() != null ? order.getStatus().ordinal() : null;
        Long totalPrice = order.getTotalAmount() != null ? order.getTotalAmount().longValue() : null;
        return new com.flash.common.api.dto.order.OrderDetailResponse(
                order.getOrderNo(),
                order.getUserId(),
                statusCode,
                totalPrice);
    }

    /**
     * 根据订单号查询订单详情
     */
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

    /**
     * 根据订单号查询订单
     */
    private OmsOrder findByOrderNo(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在");
        }
        return order;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
