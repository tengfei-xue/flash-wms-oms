package com.flash.oms.controller;

import com.flash.common.api.dto.order.OrderDetailResponse;
import com.flash.common.core.result.Result;
import com.flash.oms.dto.CreateOrderRequest;
import com.flash.oms.dto.CreateOrderResponse;
import com.flash.oms.dto.OrderPageResponse;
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

/**
 * 订单CRUD
 */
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

    /**
     * 根据订单号获取订单详情
     */
    @GetMapping("/{orderNo}")
    @Operation(summary = "获取订单", description = "根据订单号获取订单详情")
    public Result<OrderDetailResponse> getOrder(@PathVariable String orderNo) {
        return Result.success(orderService.getOrderDetail(orderNo));
    }

    /**
     * 分页查询订单列表
     */
    @GetMapping
    @Operation(summary = "订单列表", description = "分页查询订单列表")
    public Result<OrderPageResponse> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) String channelCode
    ) {
        return Result.success(orderService.pageOrders(pageNum, pageSize, status, warehouseId, channelCode));
    }

}
