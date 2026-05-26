package com.flash.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flash.wms.entity.WmsInventorySnapshot;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InventorySnapshotMapper extends BaseMapper<WmsInventorySnapshot> {
}
