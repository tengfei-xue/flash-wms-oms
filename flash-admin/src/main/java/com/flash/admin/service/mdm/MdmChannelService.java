package com.flash.admin.service.mdm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.common.api.po.mdm.MdmChannel;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.common.PageResult;
import com.flash.admin.dto.mdm.channel.MdmChannelCreateRequest;
import com.flash.admin.dto.mdm.channel.MdmChannelPageQuery;
import com.flash.admin.dto.mdm.channel.MdmChannelUpdateRequest;
import com.flash.admin.mapper.mdm.MdmChannelMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class MdmChannelService {

    private final MdmChannelMapper mdmChannelMapper;

    /**
     * 新增渠道，校验编码唯一
     */
    public MdmChannel create(MdmChannelCreateRequest request) {
        Long exists = mdmChannelMapper.selectCount(
                new LambdaQueryWrapper<MdmChannel>().eq(MdmChannel::getChannelCode, request.getChannelCode()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "渠道编码已存在");
        }
        MdmChannel channel = new MdmChannel();
        channel.setChannelCode(request.getChannelCode());
        channel.setChannelName(request.getChannelName());
        channel.setStatus(request.getStatus());
        mdmChannelMapper.insert(channel);
        return channel;
    }

    /**
     * 更新渠道
     */
    public MdmChannel update(Long id, MdmChannelUpdateRequest request) {
        // 首先通过ID获取渠道
        MdmChannel channel = getById(id);
        if (StringUtils.hasText(request.getChannelName())) {
            channel.setChannelName(request.getChannelName());
        }
        if (request.getStatus() != null) {
            channel.setStatus(request.getStatus());
        }
        mdmChannelMapper.updateById(channel);
        return channel;
    }

    /**
     * 删除渠道
     */
    public void delete(Long id) {
        getById(id);
        mdmChannelMapper.deleteById(id);
    }

    /**
     * 根据ID获取渠道
     */
    public MdmChannel getById(Long id) {
        MdmChannel channel = mdmChannelMapper.selectById(id);
        if (channel == null) {
            throw new BusinessException(ResultCode.NOT_FOUND);
        }
        return channel;
    }

    /**
     * 分页查询渠道
     */
    public PageResult<MdmChannel> page(MdmChannelPageQuery query) {
        LambdaQueryWrapper<MdmChannel> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getChannelCode())) {
            wrapper.eq(MdmChannel::getChannelCode, query.getChannelCode());
        }
        if (query.getStatus() != null) {
            wrapper.eq(MdmChannel::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(MdmChannel::getId);
        Page<MdmChannel> page = mdmChannelMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
