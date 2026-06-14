package com.flash.admin.dto.sys;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysUserPageQuery extends PageQuery {
    private String username;
    private Integer status;
}
