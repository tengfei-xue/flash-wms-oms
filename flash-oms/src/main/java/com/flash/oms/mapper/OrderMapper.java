package com.flash.oms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flash.oms.entity.OmsOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderMapper extends BaseMapper<OmsOrder> {
    @Select("SELECT create_time > NOW() - INTERVAL 30 MINUTE FROM oms_order " +
            "WHERE order_no = #{orderNo} AND deleted = 0 FOR UPDATE")
    Boolean lockAndCheckPaymentWindow(@Param("orderNo") String orderNo);
}
