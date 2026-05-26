package com.flash.oms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flash.oms.entity.OmsOrderItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderItemMapper extends BaseMapper<OmsOrderItem> {
}
