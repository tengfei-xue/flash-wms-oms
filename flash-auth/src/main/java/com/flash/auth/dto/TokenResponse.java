package com.flash.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Token响应参数
 */

@Data
@AllArgsConstructor
public class TokenResponse {

    private String token;
    private String tokenType;
    private long expiresIn;
}
