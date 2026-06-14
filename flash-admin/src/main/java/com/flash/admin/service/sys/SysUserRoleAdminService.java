package com.flash.admin.service.sys;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.admin.dto.sys.SysUserRoleBindRequest;
import com.flash.admin.mapper.sys.SysUserRoleMapper;
import com.flash.common.api.po.sys.SysUserRole;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SysUserRoleAdminService {

    private final SysUserRoleMapper sysUserRoleMapper;

    public SysUserRole bind(SysUserRoleBindRequest request) {
        Long exists = sysUserRoleMapper.selectCount(
                new LambdaQueryWrapper<SysUserRole>()
                        .eq(SysUserRole::getUserId, request.getUserId())
                        .eq(SysUserRole::getRoleId, request.getRoleId()));
        if (exists > 0) {
            throw new BusinessException(ResultCode.DATA_EXISTS.getCode(), "用户角色关系已存在");
        }
        SysUserRole relation = new SysUserRole();
        relation.setUserId(request.getUserId());
        relation.setRoleId(request.getRoleId());
        relation.setCreateTime(LocalDateTime.now());
        sysUserRoleMapper.insert(relation);
        return relation;
    }

    public void unbind(Long id) {
        if (sysUserRoleMapper.selectById(id) == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "用户角色关系不存在");
        }
        sysUserRoleMapper.deleteById(id);
    }

    public List<SysUserRole> listByUserId(Long userId) {
        return sysUserRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
    }
}
