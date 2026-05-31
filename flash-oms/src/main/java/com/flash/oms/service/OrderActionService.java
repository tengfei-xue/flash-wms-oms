package com.flash.oms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.client.WmsClient;
import com.flash.oms.client.WmsBusinessException;
import com.flash.oms.client.WmsTimeoutException;
import com.flash.oms.client.WmsUnknownException;
import com.flash.oms.dto.CancelOrderRequest;
import com.flash.oms.dto.DeliverOrderRequest;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.service.support.OrderConsumeTransactionService;
import com.flash.oms.service.support.OrderExceptionalGuard;
import com.flash.oms.service.support.OrderStateTransitionService;
import com.flash.oms.service.support.WmsReleaseRetryHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单动作服务：异常态显式拦截；状态推进与日志同事务；WMS RPC 在事务外执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderActionService {

    private final OrderMapper orderMapper;
    private final OrderDeliveryMapper orderDeliveryMapper;
    private final OrderStateTransitionService orderStateTransitionService;
    private final OrderConsumeTransactionService orderConsumeTransactionService;
    private final WmsClient wmsClient;
    private final WmsReleaseRetryHelper wmsReleaseRetryHelper;

    public OmsOrder pay(String orderNo) {
        OmsOrder current = findByOrderNo(orderNo);
        OrderExceptionalGuard.rejectRegularAction(current, "pay");
        if (current.getStatus() == OrderStatus.PAID) {
            return current;
        }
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
     * 配送出库：支持 DELIVER_EXCEPTIONAL 幂等重试；confirm 超时进入出库异常态而非简单抛错。
     */
    public OmsOrder deliver(String orderNo, DeliverOrderRequest request) {
        OmsOrder order = findByOrderNo(orderNo);
        if (order.getStatus() == OrderStatus.DELIVERING) {
            return order;
        }
        if (order.getStatus() == OrderStatus.DELIVER_EXCEPTIONAL) {
            return retryConfirmAndDeliver(orderNo, request);
        }

        OrderExceptionalGuard.rejectRegularAction(order, "deliver");

        if (order.getStatus() == OrderStatus.PACKED) {
            orderStateTransitionService.transition(orderNo, OrderStatus.PACKED,
                    ctx -> ctx.waitRider(), "WAIT_RIDER", "[履约推进] 订单号 " + orderNo + " 等待骑手接单", null);
            updateDeliveryTrack(orderNo, "[履约推进] 已通知骑手，等待取餐");
        }

        order = findByOrderNo(orderNo);
        if (order.getStatus() != OrderStatus.WAITING_RIDER) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "当前状态不允许出库配送: " + order.getStatus());
        }

        String wmsRemark = request != null && request.getRemark() != null ? request.getRemark() : "DELIVERING 配送出库";
        try {
            wmsClient.confirm(order.getOrderNo(), order.getWarehouseId(), wmsRemark);
        } catch (WmsBusinessException e) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "[WMS确认失败] 订单号 " + orderNo + ": " + e.getMessage());
        } catch (WmsTimeoutException | WmsUnknownException e) {
            orderConsumeTransactionService.phase3MarkDeliverExceptional(orderNo, e.getMessage());
            log.error("[WMS出库确认未知] 订单号 {} 已进入出库异常态，请重试 deliver: {}", orderNo, e.getMessage());
            return findByOrderNo(orderNo);
        }

        order = orderStateTransitionService.transition(orderNo, OrderStatus.WAITING_RIDER,
                ctx -> ctx.deliver(), "DELIVER", "[配送出库] 订单号 " + orderNo + " WMS 已实扣，进入配送中", null);
        updateDeliveryStatus(orderNo, "DELIVERING", "[履约推进] 骑手已接单，配送中");
        return order;
    }

    /**
     * 出库异常态专用治愈：幂等 confirm → 推进 DELIVERING。
     */
    private OmsOrder retryConfirmAndDeliver(String orderNo, DeliverOrderRequest request) {
        OmsOrder order = findByOrderNo(orderNo);
        if (order.getStatus() != OrderStatus.DELIVER_EXCEPTIONAL) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "非出库异常态，禁止走重试链路: " + order.getStatus());
        }
        String wmsRemark = request != null && request.getRemark() != null
                ? request.getRemark() : "[WMS出库对账] 订单号 " + orderNo + " 触发二次 confirm";
        log.info("[WMS出库对账恢复] 订单号 {} 处于出库异常态，触发幂等 confirm", orderNo);
        try {
            wmsClient.confirm(order.getOrderNo(), order.getWarehouseId(), wmsRemark);
        } catch (WmsBusinessException e) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "[WMS出库二次确认失败] 订单号 " + orderNo + ": " + e.getMessage());
        } catch (WmsTimeoutException | WmsUnknownException e) {
            orderConsumeTransactionService.phase3AppendDeliverExceptionalRemark(orderNo, e.getMessage());
            log.error("[WMS出库对账恢复] 订单号 {} confirm 仍未知: {}", orderNo, e.getMessage());
            return findByOrderNo(orderNo);
        }
        orderConsumeTransactionService.phase3RecoverDeliverAfterConfirmSuccess(orderNo);
        updateDeliveryStatus(orderNo, "DELIVERING", "[履约推进] 出库对账恢复成功，配送中");
        log.info("[WMS出库对账恢复] 订单号 {} 已恢复 DELIVERING", orderNo);
        return findByOrderNo(orderNo);
    }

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
