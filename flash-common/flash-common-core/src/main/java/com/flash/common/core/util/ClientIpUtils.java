package com.flash.common.core.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * 客户端真实 IP 解析工具（多层反向代理穿透）
 * <p>
 * 依序探测常见代理透传 Header，并对 {@code X-Forwarded-For} 逗号链做首段有效 IP 提取；
 * 全部无效时回退 {@link HttpServletRequest#getRemoteAddr()}。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class ClientIpUtils {

    // 未知IP常量
    private static final String UNKNOWN = "unknown";
    // 常见的代理透传Header
    private static final String[] IP_HEADER_CANDIDATES = {
            "X-Forwarded-For", // nginx
            "X-Real-IP", // apache
            "Proxy-Client-IP", // tomcat
            "WL-Proxy-Client-IP", // weblogic
            "HTTP_CLIENT_IP" // httpclient
    };

    private ClientIpUtils() {
    }

    /**
     * 从请求中解析客户端真实 IP
     *
     * @param request HTTP 请求
     * @return 真实客户端 IP，无法解析时返回 {@code unknown}
     */
    public static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return UNKNOWN;
        }
        for (String headerName : IP_HEADER_CANDIDATES) {
            // 获取请求头中的IP
            String headerValue = request.getHeader(headerName);
            String ip = extractFirstValidIp(headerValue);
            if (ip != null) {
                return ip;
            }
        }
        // 如果本次请求没有获取到常见的代理透传Headerd的IP，则回退到请求的远程地址
        String remoteAddr = request.getRemoteAddr();
        return StringUtils.hasText(remoteAddr) ? remoteAddr.trim() : UNKNOWN;
    }

    /**
     * 从 Header 值中提取第一个有效 IP（多层代理逗号链：clientIp, proxy1, proxy2）
     */
    private static String extractFirstValidIp(String headerValue) {
        if (!StringUtils.hasText(headerValue)) {
            return null;
        }
        for (String segment : headerValue.split(",")) {
            String ip = segment.trim();
            if (StringUtils.hasText(ip) && !UNKNOWN.equalsIgnoreCase(ip)) {
                return ip;
            }
        }
        return null;
    }
}
