package com.flash.oms.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.mq.OrderMessage;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.entity.OmsOrderItem;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderItemMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.service.OrderStatusLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 下单消费阶段一/阶段三：独立短事务，严禁包裹 WMS RPC。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderConsumeTransactionService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderDeliveryMapper orderDeliveryMapper;
    private final OrderStatusLogService orderStatusLogService;
    private final OrderStateTransitionService orderStateTransitionService;
    private final SkuSnapshotResolver skuSnapshotResolver;

    /**
     * 阶段一：幂等校验 + 金额风控 + 四表落库 + CREATE 日志，立即提交释放连接。
     */
    @Transactional(rollbackFor = Exception.class)
    public OrderCreationDraft phase1PersistOrder(OrderMessage message) {
        // 幂等校验：根据订单号查询订单，判断是否已经存在
        OmsOrder existing = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, message.getOrderNo()));
        if (existing != null) {
            // 如果订单已经存在，则抛出幂等异常
            throw new DuplicateOrderException(existing);
        }
        // 准备订单行输入 集合
        List<OrderAmountCalculator.LineInput> lineInputs = new ArrayList<>();
        for (OrderMessage.Line line : message.getLines()) {
            lineInputs.add(new OrderAmountCalculator.LineInput(
                    skuSnapshotResolver.resolveForPricing(line.getSkuCode()),
                    line.getQuantity(),
                    line.getChannelUnitPrice()));
        }
        // 订单金额计算
        OrderAmountCalculator.Result amount = OrderAmountCalculator.calculate(
                lineInputs,
                message.getDiscountAmount(),
                message.getDeliveryFee(),
                message.getChannelPayAmount());

        OmsOrder order = new OmsOrder();
        order.setOrderNo(message.getOrderNo());
        order.setChannelCode(message.getChannelCode());
        order.setPlatformOrderNo(message.getPlatformOrderNo());
        order.setWarehouseId(message.getWarehouseId());
        order.setUserId(message.getUserId());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setPayStatus(0);
        order.setDiscountAmount(amount.getDiscountAmount());
        order.setDeliveryFee(amount.getDeliveryFee());
        order.setTotalAmount(amount.getTotalAmount());
        order.setPayAmount(amount.getPayAmount());
        order.setItemCount(amount.getItemCount());
        order.setTotalQty(amount.getTotalQty());
        order.setExpectDeliveryTime(message.getExpectDeliveryTime());
        String remark = message.getRemark();
        if (message.getChannelOrderTime() != null) {
            remark = appendRemark(remark, "[渠道下单时间] " + message.getChannelOrderTime());
        }
        if (!amount.getPriceDriftWarnings().isEmpty()) {
            remark = appendRemark(remark, "[价格漂移审计] " + String.join("; ", amount.getPriceDriftWarnings()));
        }
        order.setRemark(remark);

        // 插入订单主表
        try {
            orderMapper.insert(order);
        } catch (DuplicateKeyException e) {
            // 如果订单已经存在，则抛出幂等异常
            OmsOrder raced = orderMapper.selectOne(
                    new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, message.getOrderNo()));
            if (raced != null) {
                throw new DuplicateOrderException(raced);
            }
            throw e;
        }

        // 插入订单行表
        List<OmsOrderItem> persistedItems = new ArrayList<>();
        for (OmsOrderItem item : amount.getItems()) {
            item.setOrderId(order.getId());
            item.setOrderNo(order.getOrderNo());
            orderItemMapper.insert(item);
            persistedItems.add(item);
        }
        // 插入订单配送表
        OmsOrderDelivery delivery = buildDelivery(message, order);
        orderDeliveryMapper.insert(delivery);

        orderStatusLogService.logTransition(order, null, OrderStatus.PENDING_PAYMENT, "CREATE",
                "[订单创建] 订单号 " + order.getOrderNo() + " 已完成本地落库，待 WMS 预占库存");

        return new OrderCreationDraft(order, persistedItems);
    }

    /**
     * 孤儿预占恢复 — 阶段一：FOR UPDATE 占坑 WMS_PROCESSING，立即提交释放行锁。
     */
    @Transactional(rollbackFor = Exception.class)
    public ReserveLockResult phase1LockOrphanReserve(String orderNo) {
        OmsOrder order = lockOrderByOrderNo(orderNo);
        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            orderStateTransitionService.transition(orderNo, OrderStatus.PENDING_PAYMENT,
                    ctx -> ctx.beginWmsProcessing(), "WMS_RESERVE_LOCK",
                    "[孤儿预占恢复] 订单号 " + orderNo + " 进入 WMS 预占占坑态", null);
        } else if (order.getStatus() != OrderStatus.WMS_PROCESSING) {
            log.info("[孤儿预占恢复] 订单号 {} 状态={}，跳过", orderNo, order.getStatus());
            return ReserveLockResult.skip();
        }
        return buildReserveLockResult(orderNo);
    }

    /**
     * WMS 异常对账恢复 — 阶段一：FOR UPDATE 占坑 WMS_PROCESSING，立即提交释放行锁。
     */
    @Transactional(rollbackFor = Exception.class)
    public ReserveLockResult phase1LockRetryReserve(String orderNo) {
        OmsOrder order = lockOrderByOrderNo(orderNo);
        if (order.getStatus() == OrderStatus.WMS_EXCEPTIONAL) {
            orderStateTransitionService.transition(orderNo, OrderStatus.WMS_EXCEPTIONAL,
                    ctx -> ctx.beginWmsProcessing(), "WMS_RETRY_LOCK",
                    "[WMS对账恢复] 订单号 " + orderNo + " 进入 WMS 预占占坑态", null);
        } else if (order.getStatus() != OrderStatus.WMS_PROCESSING) {
            log.info("[WMS对账恢复] 订单号 {} 状态={}，跳过", orderNo, order.getStatus());
            return ReserveLockResult.skip();
        }
        return buildReserveLockResult(orderNo);
    }

    /**
     * 出库 confirm — 阶段一：FOR UPDATE 占坑 DELIVER_PROCESSING，立即提交释放行锁。
     */
    @Transactional(rollbackFor = Exception.class)
    public DeliverLockResult phase1LockDeliver(String orderNo) {
        OmsOrder order = lockOrderByOrderNo(orderNo);
        if (order.getStatus() == OrderStatus.DELIVERING) {
            return DeliverLockResult.skipDelivering(order);
        }
        if (order.getStatus() == OrderStatus.DELIVER_PROCESSING) {
            OmsOrder current = orderMapper.selectOne(
                    new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
            return new DeliverLockResult(DeliverLockResult.DeliverLockOutcome.PROCEED, current, false, false);
        }
        boolean fromPacked = false;
        boolean exceptionalRetry = false;
        if (order.getStatus() == OrderStatus.DELIVER_EXCEPTIONAL) {
            exceptionalRetry = true;
            orderStateTransitionService.transition(orderNo, OrderStatus.DELIVER_EXCEPTIONAL,
                    ctx -> ctx.beginDeliverProcessing(), "DELIVER_CONFIRM_LOCK",
                    "[WMS出库对账恢复] 订单号 " + orderNo + " 进入出库 confirm 占坑态", null);
        } else {
            OrderExceptionalGuard.rejectRegularAction(order, "deliver");
            if (order.getStatus() == OrderStatus.PACKED) {
                fromPacked = true;
                orderStateTransitionService.transition(orderNo, OrderStatus.PACKED,
                        ctx -> ctx.waitRider(), "WAIT_RIDER",
                        "[履约推进] 订单号 " + orderNo + " 等待骑手接单", null);
                orderStateTransitionService.transition(orderNo, OrderStatus.WAITING_RIDER,
                        ctx -> ctx.beginDeliverProcessing(), "DELIVER_CONFIRM_LOCK",
                        "[配送出库] 订单号 " + orderNo + " 进入出库 confirm 占坑态", null);
            } else if (order.getStatus() == OrderStatus.WAITING_RIDER) {
                orderStateTransitionService.transition(orderNo, OrderStatus.WAITING_RIDER,
                        ctx -> ctx.beginDeliverProcessing(), "DELIVER_CONFIRM_LOCK",
                        "[配送出库] 订单号 " + orderNo + " 进入出库 confirm 占坑态", null);
            } else {
                throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                        "当前状态不允许出库配送: " + order.getStatus());
            }
        }
        OmsOrder current = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        return new DeliverLockResult(DeliverLockResult.DeliverLockOutcome.PROCEED, current, exceptionalRetry, fromPacked);
    }

    /**
     * 阶段三：WMS预占失败，取消订单
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3CancelAfterReserveFailure(String orderNo, String wmsReason) {
        String remark = "[WMS预占业务失败] 订单号 " + orderNo + " 库存预占失败，系统自动取消: " + wmsReason;
        OrderStatus expected = resolveReserveFailureFromStatus(orderNo);
        orderStateTransitionService.transition(orderNo, expected, ctx -> ctx.cancel(),
                "CANCEL", remark, order -> {
                    order.setCancelReason("预占失败：" + wmsReason);
                    order.setRemark(appendRemark(order.getRemark(), remark));
                });
    }

    /**
     * 阶段三：WMS预占超时，标记异常态
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3MarkWmsExceptional(String orderNo, String errorDetail) {
        String remark = "[WMS超时引发对账] 订单号 " + orderNo + " 预占结果未知，进入异常态等待二次预占确认: " + errorDetail;
        OrderStatus expected = resolveReserveFailureFromStatus(orderNo);
        orderStateTransitionService.transition(orderNo, expected,
                ctx -> ctx.markWmsExceptional(), "WMS_RESERVE_EXCEPTION", remark,
                order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS 预占 RPC 成功，从占坑态恢复待支付
     */
    @Transactional(rollbackFor = Exception.class)
    public OmsOrder phase3CompleteReserveSuccess(String orderNo, String eventCode, String remark) {
        return orderStateTransitionService.transition(orderNo, OrderStatus.WMS_PROCESSING,
                ctx -> ctx.completeOrphanReserve(), eventCode, remark,
                order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS预占成功，恢复待支付流程（兼容旧调用方）
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3RecoverAfterRetrySuccess(String orderNo) {
        phase3CompleteReserveSuccess(orderNo, "WMS_RETRY_OK",
                "[WMS对账恢复] 订单号 " + orderNo + " 二次预占确认成功，恢复待支付流程");
    }

    /**
     * 阶段三：WMS出库确认超时，标记异常态
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3MarkDeliverExceptional(String orderNo, String errorDetail) {
        String remark = "[WMS出库确认超时] 订单号 " + orderNo + " confirm 结果未知，进入出库异常态: " + errorDetail;
        orderStateTransitionService.transition(orderNo, OrderStatus.DELIVER_PROCESSING,
                ctx -> ctx.markDeliverExceptional(), "DELIVER_CONFIRM_EXCEPTION", remark,
                order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS 出库 confirm RPC 成功，进入配送中
     */
    @Transactional(rollbackFor = Exception.class)
    public OmsOrder phase3CompleteDeliverSuccess(String orderNo, String eventCode, String remark) {
        return orderStateTransitionService.transition(orderNo, OrderStatus.DELIVER_PROCESSING,
                ctx -> ctx.completeDeliver(), eventCode, remark,
                order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS出库确认成功，恢复配送中（兼容旧调用方）
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3RecoverDeliverAfterConfirmSuccess(String orderNo) {
        phase3CompleteDeliverSuccess(orderNo, "DELIVER_CONFIRM_RETRY_OK",
                "[WMS出库对账恢复] 订单号 " + orderNo + " 幂等 confirm 成功，恢复配送中");
    }

    /**
     * 阶段三：WMS出库重试失败，标记异常态
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3AppendDeliverExceptionalRemark(String orderNo, String errorDetail) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null || order.getStatus() != OrderStatus.DELIVER_EXCEPTIONAL) {
            return;
        }
        String remark = "[WMS出库重试仍未知] 订单号 " + orderNo + " confirm 仍未确认: " + errorDetail;
        order.setRemark(appendRemark(order.getRemark(), remark));
        int updated = orderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "出库异常态备注更新并发冲突");
        }
    }

    /**
     * 阶段三：WMS对账超时，标记异常态
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3AppendExceptionalRemark(String orderNo, String errorDetail) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null || order.getStatus() != OrderStatus.WMS_EXCEPTIONAL) {
            return;
        }
        String remark = "[WMS对账重试仍未知] 订单号 " + orderNo + " 二次预占仍未确认: " + errorDetail;
        order.setRemark(appendRemark(order.getRemark(), remark));
        int updated = orderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "异常态备注更新并发冲突");
        }
    }

    /**
     * 构建订单配送信息
     */
    private OmsOrderDelivery buildDelivery(OrderMessage message, OmsOrder order) {
        OmsOrderDelivery delivery = new OmsOrderDelivery();
        delivery.setOrderId(order.getId());
        delivery.setOrderNo(order.getOrderNo());
        delivery.setReceiverName(message.getReceiverName());
        delivery.setReceiverPhone(message.getReceiverPhone());
        delivery.setReceiverProvince(message.getReceiverProvince());
        delivery.setReceiverCity(message.getReceiverCity());
        delivery.setReceiverDistrict(message.getReceiverDistrict());
        delivery.setReceiverAddress(message.getReceiverAddress());
        delivery.setReceiverLng(message.getReceiverLng());
        delivery.setReceiverLat(message.getReceiverLat());
        delivery.setDeliveryStatus("WAIT_RIDER");
        delivery.setLatestTrackMsg("[履约创建] 订单已创建，等待 WMS 预占与骑手调度");
        return delivery;
    }

    /**
     * 追加备注信息
     */
    private String appendRemark(String oldRemark, String newRemark) {
        if (oldRemark == null || oldRemark.isBlank()) {
            return newRemark;
        }
        return oldRemark + " | " + newRemark;
    }

    private ReserveLockResult buildReserveLockResult(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在: " + orderNo);
        }
        List<OmsOrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OmsOrderItem>().eq(OmsOrderItem::getOrderNo, orderNo));
        if (items.isEmpty()) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(),
                    "订单号 " + orderNo + " 无明细，无法预占");
        }
        return new ReserveLockResult(true, order.getWarehouseId(), orderNo, order.getId(), items);
    }

    private OrderStatus resolveReserveFailureFromStatus(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>().eq(OmsOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在: " + orderNo);
        }
        if (order.getStatus() == OrderStatus.WMS_PROCESSING) {
            return OrderStatus.WMS_PROCESSING;
        }
        return OrderStatus.PENDING_PAYMENT;
    }

    private OmsOrder lockOrderByOrderNo(String orderNo) {
        OmsOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<OmsOrder>()
                        .eq(OmsOrder::getOrderNo, orderNo)
                        .last("FOR UPDATE"));
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "订单不存在: " + orderNo);
        }
        return order;
    }

    /**
     * 阶段一并发命中唯一键时向上抛出，由编排层做幂等分流。
     */
    public static class DuplicateOrderException extends RuntimeException {
        private final OmsOrder existing;

        public DuplicateOrderException(OmsOrder existing) {
            super("订单已存在: " + existing.getOrderNo());
            this.existing = existing;
        }

        public OmsOrder getExisting() {
            return existing;
        }
    }
}
