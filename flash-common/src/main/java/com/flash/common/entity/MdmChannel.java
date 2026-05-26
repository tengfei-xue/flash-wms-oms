package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 销售渠道字典表 {@code mdm_channel}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_channel")
public class MdmChannel extends LogicDeleteEntity {

    /**
     * 渠道编码：MEITUAN/ELEME/JDDJ/SELF
     */
    private String channelCode;

    /**
     * 渠道名称
     */
    private String channelName;

    /**
     * 状态：1启用 0停用
     */
    private Integer status;
}
