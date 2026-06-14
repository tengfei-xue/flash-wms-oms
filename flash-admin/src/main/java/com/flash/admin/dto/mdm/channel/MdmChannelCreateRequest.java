package com.flash.admin.dto.mdm.channel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MdmChannelCreateRequest {

    @NotBlank(message = "渠道编码不能为空")
    private String channelCode;

    @NotBlank(message = "渠道名称不能为空")
    private String channelName;

    @NotNull(message = "状态不能为空")
    private Integer status;
}
