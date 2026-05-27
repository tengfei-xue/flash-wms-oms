package com.flash.wms.dto.common;

import lombok.Data;

/**
 * 分页查询基类
 */
@Data
public class PageQuery {

    /**
     *  页码，从 1 开始
     */
    private Integer pageNum = 1;

    /**
     *  每页条数
     */
    private Integer pageSize = 10;

    public int resolvedPageNum() {
        return pageNum == null || pageNum < 1 ? 1 : pageNum;
    }

    public int resolvedPageSize() {
        if (pageSize == null || pageSize < 1) {
            return 10;
        }
        return Math.min(pageSize, 200);
    }
}
