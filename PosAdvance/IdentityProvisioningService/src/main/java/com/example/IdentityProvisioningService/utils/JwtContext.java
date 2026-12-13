package com.example.IdentityProvisioningService.utils;

import java.net.Authenticator;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.example.IdentityProvisioningService.exception.BusinessException;

public class JwtContext {
    public static JwtAuthenticationToken getAuthenToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth;
        }
        throw new BusinessException("Không có thông tin xác thực Merchant trong Request", HttpStatus.UNAUTHORIZED);
    }
}
