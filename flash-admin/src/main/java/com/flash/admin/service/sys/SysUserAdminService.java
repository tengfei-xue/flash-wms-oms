package com.flash.admin.service.sys;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.admin.dto.sys.SysUserCreateRequest;
import com.flash.admin.dto.sys.SysUserPageQuery;
import com.flash.admin.dto.sys.SysUserUpdateRequest;
import com.flash.admin.mapper.sys.SysUserAdminMapper;
import com.flash.common.api.dto.common.PageResult;
import com.flash.common.api.po.sys.SysUser;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class SysUserAdminService {

    private final SysUserAdminMapper sysUserAdminMapper;
    private final PasswordEncoder passwordEncoder;

    public SysUser create(SysUserCreateRequest request) {
        Long exists = sysUserAdminMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, request.getUsername()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname());
        user.setPhone(request.getPhone());
        user.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        sysUserAdminMapper.insert(user);
        user.setPassword(null);
        return user;
    }

    public SysUser update(Long id, SysUserUpdateRequest request) {
        SysUser user = getById(id);
        if (StringUtils.hasText(request.getNickname())) {
            user.setNickname(request.getNickname());
        }
        if (request.getPhone() != null) {
            user.setPhone(request.getPhone());
        }
        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }
        if (StringUtils.hasText(request.getPassword())) {
            user.setPassword(passwordEncoder.encode(request.getPassword()));
        }
        sysUserAdminMapper.updateById(user);
        user.setPassword(null);
        return user;
    }

    public void delete(Long id) {
        getById(id);
        sysUserAdminMapper.deleteById(id);
    }

    public SysUser getById(Long id) {
        SysUser user = sysUserAdminMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "用户不存在");
        }
        user.setPassword(null);
        return user;
    }

    public PageResult<SysUser> page(SysUserPageQuery query) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getUsername())) {
            wrapper.like(SysUser::getUsername, query.getUsername());
        }
        if (query.getStatus() != null) {
            wrapper.eq(SysUser::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(SysUser::getId);
        Page<SysUser> page = sysUserAdminMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        page.getRecords().forEach(u -> u.setPassword(null));
        return PageResult.from(page);
    }
}
