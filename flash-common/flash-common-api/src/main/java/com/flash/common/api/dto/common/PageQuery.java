package com.flash.common.api.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 分页查询基类（跨服务统一契约）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "分页查询基类")
public class PageQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    private Integer pageNum = 1;

    @Schema(description = "每页条数，最大 200", example = "10")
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
