package com.flash.admin.dto.mdm.channel;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道分页查询参数
 */

@Data
@EqualsAndHashCode(callSuper = true)
public class MdmChannelPageQuery extends PageQuery {

    /**
     * 渠道编码
     */
    private String channelCode;
    /**
     * 状态
     */
    private Integer status;
}
