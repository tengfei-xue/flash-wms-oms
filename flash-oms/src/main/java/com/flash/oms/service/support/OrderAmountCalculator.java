package com.flash.oms.service.support;

import com.flash.common.api.po.mdm.MdmSku;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.entity.OmsOrderItem;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 订单金额核算：以渠道下单时价格快照为准对账，MDM 实时价仅作 SKU 存在性与漂移审计，不参与拒单公式。
 */
@Slf4j
public class OrderAmountCalculator {

    /** 渠道实付与理论实付允许的最大绝对误差（元） */
    public static final BigDecimal PAY_TOLERANCE = new BigDecimal("1.00");

    /** MDM 与渠道快照价差超过该比例时记审计日志（不拒单） */
    private static final BigDecimal MDM_DRIFT_WARN_RATIO = new BigDecimal("0.30");

    private OrderAmountCalculator() {
    }

    /**
     * 订单金额核算
     */
    public static Result calculate(List<LineInput> lines, BigDecimal discountAmount, BigDecimal deliveryFee,
                                   BigDecimal channelPayAmount) {
        //初始化一个集合用于存储价格漂移警告信息
        List<String> driftWarnings = new ArrayList<>();
        // 初始化商品价格
        BigDecimal goodsAmount = BigDecimal.ZERO;
        // 初始化订单商品总数量
        int totalQty = 0;
        List<OmsOrderItem> builtItems = new ArrayList<>();
        int lineNo = 1;
        for (LineInput line : lines) {
            //首先确保渠道成交价快照存在且大于0
            BigDecimal unitPrice = requireChannelUnitPrice(line);
            // sku.salePrice = MDM 参考售价；unitPrice = 渠道成交价快照，二者分离才可做漂移审计
            auditMdmPriceDrift(line.sku(), unitPrice, driftWarnings);
            //计算行金额
            BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(line.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            OmsOrderItem item = new OmsOrderItem();
            item.setLineNo(lineNo++);
            item.setSkuId(line.sku().getId());
            item.setSkuCode(line.sku().getSkuCode());
            item.setSkuName(line.sku().getSkuName());
            item.setUnitPrice(unitPrice);
            item.setQuantity(line.quantity());
            item.setLineAmount(lineAmount);
            item.setItemStatus(OmsOrderItem.STATUS_NORMAL);
            builtItems.add(item);
            goodsAmount = goodsAmount.add(lineAmount);
            totalQty += line.quantity();
        }

        goodsAmount = goodsAmount.setScale(2, RoundingMode.HALF_UP);
        // 逐行 HALF_UP 后重算行合计，与循环累加值比对并均摊尾差到最后一行（避免分位进位不一致）
        BigDecimal lineSum = builtItems.stream()
                .map(OmsOrderItem::getLineAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        // 行金额逐行 HALF_UP 后与累加和的尾数差，均摊至最后一行
        BigDecimal tailDiff = goodsAmount.subtract(lineSum).setScale(2, RoundingMode.HALF_UP);
        if (tailDiff.compareTo(BigDecimal.ZERO) != 0 && !builtItems.isEmpty()) {
            OmsOrderItem last = builtItems.get(builtItems.size() - 1);
            last.setLineAmount(last.getLineAmount().add(tailDiff).setScale(2, RoundingMode.HALF_UP));
            lineSum = lineSum.add(tailDiff).setScale(2, RoundingMode.HALF_UP);
        }
        goodsAmount = lineSum;

        BigDecimal delivery = nvl(deliveryFee).setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = nvl(discountAmount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal theoreticalTotal = lineSum.add(delivery).setScale(2, RoundingMode.HALF_UP);
        BigDecimal theoreticalPay = theoreticalTotal.subtract(discount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        if (channelPayAmount != null) {
            BigDecimal channelPay = channelPayAmount.setScale(2, RoundingMode.HALF_UP);
            // 计算渠道实付与理论实付的绝对差额
            BigDecimal diff = theoreticalPay.subtract(channelPay).abs();
            if (diff.compareTo(PAY_TOLERANCE) > 0) {
                throw new BusinessException(ResultCode.ORDER_AMOUNT_RISK.getCode(),
                        String.format("渠道实付与快照理论实付偏差过大: 理论=%s 渠道=%s 偏差=%s 阈值=%s",
                                theoreticalPay, channelPay, diff, PAY_TOLERANCE));
            }
        }

        if (theoreticalPay.compareTo(theoreticalTotal.subtract(discount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)) != 0) {
            throw new BusinessException(ResultCode.ORDER_AMOUNT_RISK.getCode(), "订单金额内部平衡校验失败");
        }

        return new Result(lineSum, theoreticalTotal, theoreticalPay, discount, delivery, builtItems,
                builtItems.size(), totalQty, driftWarnings);
    }

    private static BigDecimal requireChannelUnitPrice(LineInput line) {
        if (line.channelUnitPrice() == null || line.channelUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "渠道成交价快照不能为空且须大于0: sku=" + line.sku().getSkuCode());
        }
        return line.channelUnitPrice().setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 审核MDM价格漂移
     */
    private static void auditMdmPriceDrift(MdmSku sku, BigDecimal channelPrice, List<String> warnings) {
        BigDecimal mdmPrice = nvl(sku.getSalePrice());
        if (mdmPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        // 计算商品参考售价与渠道快照价的差额与比例
        BigDecimal diff = channelPrice.subtract(mdmPrice).abs();
        BigDecimal ratio = diff.divide(mdmPrice, 4, RoundingMode.HALF_UP);
        if (ratio.compareTo(MDM_DRIFT_WARN_RATIO) > 0) {
            String msg = String.format("SKU[%s] 渠道快照价=%s MDM现价=%s 漂移=%s%%",
                    sku.getSkuCode(), channelPrice, mdmPrice,
                    ratio.multiply(new BigDecimal("100")).setScale(1, RoundingMode.HALF_UP));
            warnings.add(msg);
            log.warn("[价格漂移审计] {}", msg);
        }
    }

    public record LineInput(MdmSku sku, int quantity, BigDecimal channelUnitPrice) {
    }

    @Getter
    public static class Result {
        private final BigDecimal goodsAmount;
        private final BigDecimal totalAmount;
        private final BigDecimal payAmount;
        private final BigDecimal discountAmount;
        private final BigDecimal deliveryFee;
        private final List<OmsOrderItem> items;
        private final int itemCount;
        private final int totalQty;
        private final List<String> priceDriftWarnings;

        public Result(BigDecimal goodsAmount, BigDecimal totalAmount, BigDecimal payAmount,
                      BigDecimal discountAmount, BigDecimal deliveryFee,
                      List<OmsOrderItem> items, int itemCount, int totalQty, List<String> priceDriftWarnings) {
            this.goodsAmount = goodsAmount;
            this.totalAmount = totalAmount;
            this.payAmount = payAmount;
            this.discountAmount = discountAmount;
            this.deliveryFee = deliveryFee;
            this.items = items;
            this.itemCount = itemCount;
            this.totalQty = totalQty;
            this.priceDriftWarnings = priceDriftWarnings;
        }
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
