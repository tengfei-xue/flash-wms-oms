package com.flash.oms.controller;

import com.flash.auth.client.constant.PermissionExpressions;
import com.flash.common.core.result.Result;
import com.flash.oms.entity.OmsOrderStatusLog;
import com.flash.oms.service.OrderStatusLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 订单状态日志
 */
@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Tag(name = "订单状态日志")
public class OrderStatusLogController {

    private final OrderStatusLogService orderStatusLogService;

    /**
     * 按订单号查询状态流转日志
     */
    @GetMapping("/{orderNo}/status-logs")
    @PreAuthorize(PermissionExpressions.OMS_ORDER_READ)
    @Operation(summary = "状态流转日志", description = "按订单号查询状态流转日志")
    public Result<List<OmsOrderStatusLog>> list(@PathVariable String orderNo) {
        return Result.success(orderStatusLogService.listByOrderNo(orderNo));
    }
}

