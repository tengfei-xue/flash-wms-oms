package com.flash.admin.service.sys;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.admin.dto.sys.SysRolePermissionAssignRequest;
import com.flash.admin.mapper.sys.SysPermissionMapper;
import com.flash.admin.mapper.sys.SysRolePermissionMapper;
import com.flash.common.api.po.sys.SysPermission;
import com.flash.common.api.po.sys.SysRolePermission;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SysPermissionAdminService {

    private final SysPermissionMapper sysPermissionMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;

    public List<SysPermission> listAll() {
        return sysPermissionMapper.selectList(
                new LambdaQueryWrapper<SysPermission>()
                        .eq(SysPermission::getStatus, 1)
                        .orderByAsc(SysPermission::getId));
    }

    public List<String> listPermissionCodesByRoleId(Long roleId) {
        List<SysRolePermission> bindings = sysRolePermissionMapper.selectList(
                new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        if (bindings.isEmpty()) {
            return List.of();
        }
        Set<Long> permissionIds = bindings.stream()
                .map(SysRolePermission::getPermissionId)
                .collect(Collectors.toSet());
        return sysPermissionMapper.selectBatchIds(permissionIds).stream()
                .map(SysPermission::getPermCode)
                .sorted()
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void assignRolePermissions(Long roleId, SysRolePermissionAssignRequest request) {
        List<SysPermission> permissions = sysPermissionMapper.selectList(
                new LambdaQueryWrapper<SysPermission>()
                        .in(SysPermission::getPermCode, request.getPermissionCodes())
                        .eq(SysPermission::getStatus, 1));
        if (permissions.size() != request.getPermissionCodes().size()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "存在无效的权限编码");
        }
        sysRolePermissionMapper.delete(
                new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        for (SysPermission permission : permissions) {
            SysRolePermission binding = new SysRolePermission();
            binding.setRoleId(roleId);
            binding.setPermissionId(permission.getId());
            sysRolePermissionMapper.insert(binding);
        }
    }
}
