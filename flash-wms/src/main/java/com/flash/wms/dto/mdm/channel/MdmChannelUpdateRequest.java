package com.flash.wms.dto.mdm.channel;

import lombok.Data;

@Data
public class MdmChannelUpdateRequest {

    private String channelName;
    private Integer status;
}
