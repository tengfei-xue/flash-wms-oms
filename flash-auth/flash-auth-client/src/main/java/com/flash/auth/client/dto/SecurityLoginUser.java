package com.flash.auth.client.dto;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Spring Security 上下文中的登录主体（全栈审计与安全框架统一载体）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Getter
public class SecurityLoginUser implements UserDetails {

    private static final long serialVersionUID = 1L;

    /** 业务用户主键；内网 RPC 系统调用时为 0 */
    private final Long userId;
    /** 登录名；网关透传或 JWT subject */
    private final String username;
    /** 角色编码，如 ADMIN、WAREHOUSE_OP */
    private final List<String> roles;
    /** 权限编码，如 oms:order:read；供 hasAuthority 使用 */
    private final List<String> permissions;
    /** 账号是否可用 */
    private final boolean enabled;

    public SecurityLoginUser(Long userId, String username, List<String> roles, boolean enabled) {
        this(userId, username, roles, List.of(), enabled);
    }

    public SecurityLoginUser(Long userId, String username, List<String> roles,
                             List<String> permissions, boolean enabled) {
        this.userId = userId;
        this.username = username;
        this.roles = roles == null ? List.of() : List.copyOf(roles);
        this.permissions = permissions == null ? List.of() : List.copyOf(permissions);
        this.enabled = enabled;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (String role : roles) {
            authorities.add(new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role));
        }
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
