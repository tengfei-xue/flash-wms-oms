package com.flash.admin.dto.sys;

import com.flash.common.api.dto.common.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysRolePageQuery extends PageQuery {
    private String roleCode;
    private Integer status;
}
