package com.flash.oms.service;



import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.dto.CancelOrderRequest;
import com.flash.oms.dto.DeliverOrderRequest;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.service.support.DeliverLockResult;
import com.flash.oms.service.support.InventoryRpcSupport;
import com.flash.oms.service.support.OrderConsumeTransactionService;
import com.flash.oms.service.support.OrderExceptionalGuard;
import com.flash.oms.service.support.OrderStateTransitionService;
import com.flash.oms.service.support.WmsReleaseRetryHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderActionService {
    private final OrderMapper orderMapper;
    private final OrderDeliveryMapper orderDeliveryMapper;
    private final OrderStateTransitionService orderStateTransitionService;
    private final OrderConsumeTransactionService orderConsumeTransactionService;
    private final InventoryRpcSupport inventoryRpcSupport;
    private final WmsReleaseRetryHelper wmsReleaseRetryHelper;

    /**
     * 支付：支持幂等；pay 超时进入支付异常态而非简单抛错。
     */
    @Transactional(rollbackFor = Exception.class)
    public OmsOrder pay(String orderNo) {
        Boolean payable = orderMapper.lockAndCheckPaymentWindow(orderNo);
        // 首先根据订单号查询订单
        OmsOrder current = findByOrderNo(orderNo);
        // 对订单状态进行校验
        OrderExceptionalGuard.rejectRegularAction(current, "pay");
        // 如果订单状态为已支付，则直接返回
        if (current.getStatus() == OrderStatus.PAID) {
            return current;
        }
        if (!Boolean.TRUE.equals(payable)) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "订单不在有效支付窗口内");
        }
        // 调用订单状态转移服务，将订单状态从待支付状态转移到已支付状态
        OmsOrder order = orderStateTransitionService.transition(orderNo, OrderStatus.PENDING_PAYMENT,
                ctx -> ctx.pay(), "PAY", "[支付成功] 订单号 " + orderNo + " 用户完成支付", o -> {
                    o.setPayStatus(1);
                    o.setPayTime(LocalDateTime.now());
                    BigDecimal total = nvl(o.getTotalAmount());
                    BigDecimal discount = nvl(o.getDiscountAmount());
                    o.setPayAmount(total.subtract(discount).max(BigDecimal.ZERO));
                });
        updateDeliveryTrack(orderNo, "[履约推进] 已支付，等待分配仓库");
        return order;
    }

    /**
     * 分配仓库：支持幂等；allocate 超时进入分配异常态而非简单抛错。
     */
    public OmsOrder allocate(String orderNo) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "allocate");
        if (current.getStatus() == OrderStatus.ALLOCATING) {
            return current;
        }
        OmsOrder order = orderStateTransitionService.transition(orderNo, OrderStatus.PAID,
                ctx -> ctx.allocate(), "ALLOCATE", "[仓内作业] 订单号 " + orderNo + " 已分配仓库", null);
        updateDeliveryTrack(orderNo, "[履约推进] 已分配仓库，等待拣货");
        return order;
    }

    /**
     * 拣货：支持幂等；pick 超时进入拣货异常态而非简单抛错。
     */
    public OmsOrder pick(String orderNo) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "pick");
        if (current.getStatus() == OrderStatus.PICKING) {
            return current;
        }
        OmsOrder order = orderStateTransitionService.transition(orderNo, OrderStatus.ALLOCATING,
                ctx -> ctx.pick(), "PICK", "[仓内作业] 订单号 " + orderNo + " 开始拣货", null);
        updateDeliveryTrack(orderNo, "[履约推进] 拣货中，等待打包");
        return order;
    }

    /**
     * 打包：支持幂等；pack 超时进入打包异常态而非简单抛错。
     */
    public OmsOrder pack(String orderNo) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "pack");
        if (current.getStatus() == OrderStatus.PACKED) {
            return current;
        }
        OmsOrder order = orderStateTransitionService.transition(orderNo, OrderStatus.PICKING,
                ctx -> ctx.pack(), "PACK", "[仓内作业] 订单号 " + orderNo + " 打包完成", null);
        updateDeliveryTrack(orderNo, "[履约推进] 已打包，等待骑手接单");
        return order;
    }

    /**
     * 配送出库：阶段一占坑 → 阶段二无锁 confirm RPC → 阶段三短事务收尾。
     */
    public OmsOrder deliver(String orderNo, DeliverOrderRequest request) {
        DeliverLockResult lock = orderConsumeTransactionService.phase1LockDeliver(orderNo);
        if (lock.outcome() == DeliverLockResult.DeliverLockOutcome.ALREADY_DELIVERING) {
            return lock.order();
        }
        if (lock.outcome() == DeliverLockResult.DeliverLockOutcome.SKIP) {
            return findByOrderNo(orderNo);
        }

        OmsOrder order = lock.order();
        if (lock.fromPacked()) {
            updateDeliveryTrack(orderNo, "[履约推进] 已通知骑手，等待取餐");
        }

        String wmsRemark = resolveDeliverRemark(request, orderNo, lock.exceptionalRetry());
        try {
            inventoryRpcSupport.confirm(order.getOrderNo(), order.getWarehouseId(), wmsRemark);
        } catch (BusinessException e) {
            return handleDeliverConfirmFailure(orderNo, lock.exceptionalRetry(), e);
        }

        String eventCode = lock.exceptionalRetry() ? "DELIVER_CONFIRM_RETRY_OK" : "DELIVER";
        String remark = lock.exceptionalRetry()
                ? "[WMS出库对账恢复] 订单号 " + orderNo + " 幂等 confirm 成功，恢复配送中"
                : "[配送出库] 订单号 " + orderNo + " WMS 已实扣，进入配送中";
        OmsOrder delivered = orderConsumeTransactionService.phase3CompleteDeliverSuccess(orderNo, eventCode, remark);
        updateDeliveryStatus(orderNo, "DELIVERING", lock.exceptionalRetry()
                ? "[履约推进] 出库对账恢复成功，配送中"
                : "[履约推进] 骑手已接单，配送中");
        if (lock.exceptionalRetry()) {
            log.info("[WMS出库对账恢复] 订单号 {} 已恢复 DELIVERING", orderNo);
        }
        return delivered;
    }

    private OmsOrder handleDeliverConfirmFailure(String orderNo, boolean exceptionalRetry, BusinessException e) {
        if (isInvokeUnknown(e)) {
            orderConsumeTransactionService.phase3MarkDeliverExceptional(orderNo, e.getMessage());
            if (exceptionalRetry) {
                log.error("[WMS出库对账恢复] 订单号 {} confirm 仍未知: {}", orderNo, e.getMessage());
            } else {
                log.error("[WMS出库确认未知] 订单号 {} 已进入出库异常态，请重试 deliver: {}", orderNo, e.getMessage());
            }
            return findByOrderNo(orderNo);
        }
        throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                (exceptionalRetry ? "[WMS出库二次确认失败] " : "[WMS确认失败] ")
                        + "订单号 " + orderNo + ": " + e.getMessage());
    }

    private String resolveDeliverRemark(DeliverOrderRequest request, String orderNo, boolean exceptionalRetry) {
        if (request != null && request.getRemark() != null) {
            return request.getRemark();
        }
        return exceptionalRetry
                ? "[WMS出库对账] 订单号 " + orderNo + " 触发二次 confirm"
                : "DELIVERING 配送出库";
    }

    /**
     * 签收：支持幂等；sign 超时进入签收异常态而非简单抛错。
     */
    public OmsOrder sign(String orderNo) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "sign");
        if (current.getStatus() == OrderStatus.SIGNED) {
            return current;
        }
        OmsOrder order = orderStateTransitionService.transition(orderNo, OrderStatus.DELIVERING,
                ctx -> ctx.sign(), "SIGN", "[签收完成] 订单号 " + orderNo + " 用户已签收", o -> o.setSignTime(LocalDateTime.now()));
        updateDeliveryStatus(orderNo, "SIGNED", "[履约完成] 订单已签收");
        return order;
    }

    /**
     * 取消：支持幂等；cancel 超时进入取消异常态而非简单抛错。
     */
    public OmsOrder cancel(String orderNo, CancelOrderRequest request) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "cancel");
        if (current.getStatus() == OrderStatus.CANCELLED) {
            wmsReleaseRetryHelper.releaseWithRetry(orderNo, current.getCancelReason());
            return current;
        }
        String reason = request != null && request.getReason() != null ? request.getReason() : "用户取消";
        OrderStatus fromStatus = current.getStatus();
        OmsOrder order = orderStateTransitionService.transition(orderNo, null,
                ctx -> ctx.cancel(), "CANCEL", "[订单取消] 订单号 " + orderNo + " 原因: " + reason, o -> o.setCancelReason(reason));
        wmsReleaseRetryHelper.releaseWithRetry(orderNo, reason);
        updateDeliveryTrack(orderNo, "[履约终止] 订单已取消：" + reason);
        log.info("[订单取消] 订单号 {} 本地已取消(自{}), WMS释放已确认", orderNo, fromStatus);
        return order;

    }

    /**
     * 判断是否为未知调用异常
     */
    private boolean isInvokeUnknown(BusinessException e) {
        return e.getCode() == ResultCode.INTERFACE_OUTER_INVOKE_UNKNOWN.getCode();
    }

    /**
     * 更新配送轨迹
     */
    private void updateDeliveryTrack(String orderNo, String trackMsg) {
        OmsOrderDelivery delivery = orderDeliveryMapper.selectOne(
                new LambdaQueryWrapper<OmsOrderDelivery>().eq(OmsOrderDelivery::getOrderNo, orderNo));
        if (delivery == null) {
            return;
        }
        delivery.setLatestTrackMsg(trackMsg);
        int updated = orderDeliveryMapper.updateById(delivery);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "配送轨迹并发冲突，更新失败");
        }
    }

    /**
     * 更新配送信息
     */
    private void updateDeliveryStatus(String orderNo, String deliveryStatus, String trackMsg) {
        OmsOrderDelivery delivery = orderDeliveryMapper.selectOne(
                new LambdaQueryWrapper<OmsOrderDelivery>().eq(OmsOrderDelivery::getOrderNo, orderNo));
        if (delivery == null) {
            return;
        }
        delivery.setDeliveryStatus(deliveryStatus);
        delivery.setLatestTrackMsg(trackMsg);
        int updated = orderDeliveryMapper.updateById(delivery);
        if (updated == 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "配送信息并发冲突，更新失败");
        }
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

    /**
     * 如果值为空则返回0
     */
    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}


