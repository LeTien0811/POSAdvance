package com.example.IdentityProvisioningService.config;

import java.util.Collections;
import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;

import com.example.IdentityProvisioningService.dto.JwtUserInfo;
import com.example.IdentityProvisioningService.utils.JwtContext;
import com.example.IdentityProvisioningService.exception.BusinessException;

public class SecurityUtils {
    
    public static String getCurrentMerchantId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            // Ưu tiên claim 'merchant_id' làm merchant_id
            if (jwt.hasClaim("merchant_id")) {
                return jwt.getClaimAsString("merchant_id");
            }
            return jwt.getSubject();
        }
        throw new IllegalStateException("Không có thông tin xác thực Merchant (Merchant) trong Request");
    }

    public static String getCurrentUserEmail() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            if (jwt.hasClaim("email")) {
                return jwt.getClaimAsString("email");
            }
            return jwt.getSubject();
        }
        throw new IllegalStateException("Không có thông tin xác thực Merchant (Merchant) trong Request");
    }

    public static JwtUserInfo getCurrentUserName() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            String name = jwt.getClaimAsString("name");
            String givenName = jwt.getClaimAsString("given_name");
            String familyName = jwt.getClaimAsString("family_name");

            if (name == null || name.trim().isEmpty()) {
                name = (familyName != null ? familyName + " " : "") + (givenName != null ? givenName : "");
            }
            return new JwtUserInfo(givenName, familyName, name);
        }
        throw new BusinessException("Không có thông tin xác thực Merchant (Merchant) trong Request");
    }

    public static List<String> getRolesCurrentUser() {
        JwtAuthenticationToken jwtAuth = JwtContext.getAuthenToken();
        if (jwtAuth.getAuthorities() == null || jwtAuth.getAuthorities().isEmpty()) {
            return Collections.emptyList();
        }
        return jwtAuth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }
}
