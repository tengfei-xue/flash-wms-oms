package com.flash.oms.controller;

import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.core.result.Result;
import com.flash.oms.dto.CancelOrderRequest;
import com.flash.oms.dto.DeliverOrderRequest;
import com.flash.oms.dto.OrderDetailResponse;
import com.flash.oms.service.OrderActionService;
import com.flash.oms.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 动作式 API：通过状态机推进订单状态
 */
@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Tag(name = "订单动作")
@PreAuthorize("hasAuthority('" + PermissionCodes.OMS_ORDER_WRITE + "')")
public class OrderActionController {

    private final OrderActionService orderActionService;
    private final OrderService orderService;

    /**
     * 支付
     */
    @PostMapping("/{orderNo}/pay")
    @Operation(summary = "支付")
    public Result<OrderDetailResponse> pay(@PathVariable String orderNo) {
        orderActionService.pay(orderNo);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 分配仓库
     */
    @PostMapping("/{orderNo}/allocate")
    @Operation(summary = "分配仓库")
    public Result<OrderDetailResponse> allocate(@PathVariable String orderNo) {
        orderActionService.allocate(orderNo);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 拣货
     */
    @PostMapping("/{orderNo}/pick")
    @Operation(summary = "拣货")
    public Result<OrderDetailResponse> pick(@PathVariable String orderNo) {
        orderActionService.pick(orderNo);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 打包
     */
    @PostMapping("/{orderNo}/pack")
    @Operation(summary = "打包")
    public Result<OrderDetailResponse> pack(@PathVariable String orderNo) {
        orderActionService.pack(orderNo);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 配送出库
     */
    @PostMapping("/{orderNo}/deliver")
    @Operation(summary = "出库配送（DELIVERING）", description = "进入 DELIVERING 前会调用 WMS confirm 进行实扣")
    public Result<OrderDetailResponse> deliver(@PathVariable String orderNo, @RequestBody(required = false) DeliverOrderRequest request) {
        orderActionService.deliver(orderNo, request);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 签收
     */
    @PostMapping("/{orderNo}/sign")
    @Operation(summary = "签收")
    public Result<OrderDetailResponse> sign(@PathVariable String orderNo) {
        orderActionService.sign(orderNo);
        return Result.success(orderService.getOrder(orderNo));
    }

    /**
     * 取消订单
     */
    @PostMapping("/{orderNo}/cancel")
    @Operation(summary = "取消订单", description = "取消后会调用 WMS release 释放预占")
    public Result<OrderDetailResponse> cancel(@PathVariable String orderNo, @Valid @RequestBody CancelOrderRequest request) {
        orderActionService.cancel(orderNo, request);
        return Result.success(orderService.getOrder(orderNo));
    }
}

