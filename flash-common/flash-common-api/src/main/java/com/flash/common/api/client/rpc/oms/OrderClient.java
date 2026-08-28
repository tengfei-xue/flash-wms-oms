package com.flash.common.api.client.rpc.oms;

import com.flash.common.api.dto.order.OrderDetailResponse;
import com.flash.common.core.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 订单服务 Feign 契约（WMS / AI → flash-oms）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@FeignClient(
        name = "flash-oms",
        contextId = "remoteOrderClient",
        path = "/orders")
public interface OrderClient {

    /**
     * 按订单号查询订单瘦详情（供 RPC）。
     * 路径为 GET /{orderNo}/brief；REST 主路径 GET /{orderNo} 返回富详情，二者勿混用。
     */
    @GetMapping("/{orderNo}/brief")
    Result<OrderDetailResponse> getOrderDetail(@PathVariable("orderNo") String orderNo);
}
