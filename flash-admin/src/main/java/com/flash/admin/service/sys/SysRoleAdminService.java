package com.flash.admin.service.sys;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.flash.admin.dto.sys.SysRoleCreateRequest;
import com.flash.admin.dto.sys.SysRolePageQuery;
import com.flash.admin.dto.sys.SysRoleUpdateRequest;
import com.flash.admin.mapper.sys.SysRoleMapper;
import com.flash.common.api.dto.common.PageResult;
import com.flash.common.api.po.sys.SysRole;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class SysRoleAdminService {

    private final SysRoleMapper sysRoleMapper;

    public SysRole create(SysRoleCreateRequest request) {
        Long exists = sysRoleMapper.selectCount(
                new LambdaQueryWrapper<SysRole>().eq(SysRole::getRoleCode, request.getRoleCode()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "角色编码已存在");
        }
        SysRole role = new SysRole();
        role.setRoleCode(request.getRoleCode());
        role.setRoleName(request.getRoleName());
        role.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        role.setRemark(request.getRemark());
        sysRoleMapper.insert(role);
        return role;
    }

    public SysRole update(Long id, SysRoleUpdateRequest request) {
        SysRole role = getById(id);
        if (StringUtils.hasText(request.getRoleName())) {
            role.setRoleName(request.getRoleName());
        }
        if (request.getStatus() != null) {
            role.setStatus(request.getStatus());
        }
        if (request.getRemark() != null) {
            role.setRemark(request.getRemark());
        }
        sysRoleMapper.updateById(role);
        return role;
    }

    public void delete(Long id) {
        getById(id);
        sysRoleMapper.deleteById(id);
    }

    public SysRole getById(Long id) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "角色不存在");
        }
        return role;
    }

    public PageResult<SysRole> page(SysRolePageQuery query) {
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getRoleCode())) {
            wrapper.eq(SysRole::getRoleCode, query.getRoleCode());
        }
        if (query.getStatus() != null) {
            wrapper.eq(SysRole::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(SysRole::getId);
        Page<SysRole> page = sysRoleMapper.selectPage(
                new Page<>(query.resolvedPageNum(), query.resolvedPageSize()), wrapper);
        return PageResult.from(page);
    }
}
