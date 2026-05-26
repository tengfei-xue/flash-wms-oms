package com.flash.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flash.wms.entity.WmsInventory;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InventoryMapper extends BaseMapper<WmsInventory> {
}
