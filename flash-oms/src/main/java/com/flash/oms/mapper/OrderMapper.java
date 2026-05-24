package com.flash.oms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flash.oms.order.domain.Order;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
