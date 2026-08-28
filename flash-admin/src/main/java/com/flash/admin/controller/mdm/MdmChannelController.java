package com.flash.admin.controller.mdm;

import com.flash.common.api.po.mdm.MdmChannel;
import com.flash.common.core.result.Result;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.channel.MdmChannelCreateRequest;
import com.flash.admin.dto.mdm.channel.MdmChannelPageQuery;
import com.flash.admin.dto.mdm.channel.MdmChannelUpdateRequest;
import com.flash.admin.service.mdm.MdmChannelService;
import com.flash.auth.client.constant.PermissionCodes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 渠道管理
 */
@RestController
@RequestMapping("/mdm/channels")
@RequiredArgsConstructor
public class MdmChannelController {

    private final MdmChannelService mdmChannelService;

    /**
     * 创建渠道
     */
    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmChannel> create(@Valid @RequestBody MdmChannelCreateRequest request) {
        return Result.success(mdmChannelService.create(request));
    }

    /**
     * 更新渠道
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<MdmChannel> update(@PathVariable Long id, @RequestBody MdmChannelUpdateRequest request) {
        return Result.success(mdmChannelService.update(id, request));
    }

    /**
     * 删除渠道
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_WRITE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        mdmChannelService.delete(id);
        return Result.success();
    }

    /**
     * 根据ID获取渠道
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<MdmChannel> get(@PathVariable Long id) {
        return Result.success(mdmChannelService.getById(id));
    }

    /**
     * 分页查询渠道
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.MDM_READ + "')")
    public Result<PageResult<MdmChannel>> page(MdmChannelPageQuery query) {
        return Result.success(mdmChannelService.page(query));
    }
}
