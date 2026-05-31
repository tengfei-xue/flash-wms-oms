package com.flash.oms.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.entity.MdmSku;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.dto.OrderMessage;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.entity.OmsOrderDelivery;
import com.flash.oms.entity.OmsOrderItem;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.mapper.MdmSkuMapper;
import com.flash.oms.mapper.OrderDeliveryMapper;
import com.flash.oms.mapper.OrderItemMapper;
import com.flash.oms.mapper.OrderMapper;
import com.flash.oms.service.OrderStatusLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 下单消费阶段一/阶段三：独立短事务，严禁包裹 WMS RPC。
 */
@Service
@RequiredArgsConstructor
public class OrderConsumeTransactionService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderDeliveryMapper orderDeliveryMapper;
    private final MdmSkuMapper mdmSkuMapper;
    private final OrderStatusLogService orderStatusLogService;
    private final OrderStateTransitionService orderStateTransitionService;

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
            MdmSku sku = findSkuByCode(line.getSkuCode());
            lineInputs.add(new OrderAmountCalculator.LineInput(sku, line.getQuantity(), line.getChannelUnitPrice()));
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
     * 阶段三：WMS预占失败，取消订单
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3CancelAfterReserveFailure(String orderNo, String wmsReason) {
        String remark = "[WMS预占业务失败] 订单号 " + orderNo + " 库存预占失败，系统自动取消: " + wmsReason;
        orderStateTransitionService.transition(orderNo, OrderStatus.PENDING_PAYMENT, ctx -> ctx.cancel(),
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
        orderStateTransitionService.transitionFrom(orderNo, OrderStatus.PENDING_PAYMENT, OrderStatus.WMS_EXCEPTIONAL,
                "WMS_RESERVE_EXCEPTION", remark, order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS预占成功，恢复待支付流程
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3RecoverAfterRetrySuccess(String orderNo) {
        String remark = "[WMS对账恢复] 订单号 " + orderNo + " 二次预占确认成功，恢复待支付流程";
        orderStateTransitionService.transitionFrom(orderNo, OrderStatus.WMS_EXCEPTIONAL, OrderStatus.PENDING_PAYMENT,
                "WMS_RETRY_OK", remark, order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS出库确认超时，标记异常态
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3MarkDeliverExceptional(String orderNo, String errorDetail) {
        String remark = "[WMS出库确认超时] 订单号 " + orderNo + " confirm 结果未知，进入出库异常态: " + errorDetail;
        orderStateTransitionService.transitionFrom(orderNo, OrderStatus.WAITING_RIDER, OrderStatus.DELIVER_EXCEPTIONAL,
                "DELIVER_CONFIRM_EXCEPTION", remark, order -> order.setRemark(appendRemark(order.getRemark(), remark)));
    }

    /**
     * 阶段三：WMS出库确认成功，恢复配送中
     */
    @Transactional(rollbackFor = Exception.class)
    public void phase3RecoverDeliverAfterConfirmSuccess(String orderNo) {
        String remark = "[WMS出库对账恢复] 订单号 " + orderNo + " 幂等 confirm 成功，恢复配送中";
        orderStateTransitionService.transitionFrom(orderNo, OrderStatus.DELIVER_EXCEPTIONAL, OrderStatus.DELIVERING,
                "DELIVER_CONFIRM_RETRY_OK", remark, order -> order.setRemark(appendRemark(order.getRemark(), remark)));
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

    private MdmSku findSkuByCode(String skuCode) {
        MdmSku sku = mdmSkuMapper.selectOne(
                new LambdaQueryWrapper<MdmSku>().eq(MdmSku::getSkuCode, skuCode));
        if (sku == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "SKU 不存在: " + skuCode);
        }
        return sku;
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
