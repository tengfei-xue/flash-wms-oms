package com.flash.oms.controller;

import com.flash.common.result.Result;
import com.flash.oms.dto.CreateOrderRequest;
import com.flash.oms.dto.CreateOrderResponse;
import com.flash.oms.dto.OrderDetailResponse;
import com.flash.oms.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Tag(name = "订单管理")
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    @Operation(summary = "创建订单", description = "根据订单信息创建订单")
    public Result<CreateOrderResponse> createOrder(@Valid @RequestBody CreateOrderRequest request) {
        return Result.success(orderService.submitOrder(request));
    }

    @GetMapping("/{orderNo}")
    @Operation(summary = "获取订单", description = "根据订单号获取订单详情")
    public Result<OrderDetailResponse> getOrder(@PathVariable String orderNo) {
        return Result.success(orderService.getOrder(orderNo));
    }


    @PostMapping("/{orderNo}/transition")
    @Operation(summary = "订单状态转换", description = "根据订单号和操作转换订单状态")
    public Result<OrderDetailResponse> transition(
            @PathVariable String orderNo,
            @RequestParam String action) {
        return Result.success(orderService.transitionOrder(orderNo, action));
    }
}
