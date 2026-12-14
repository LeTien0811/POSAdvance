package com.posadvance.platform.iam.internal;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeycloakRoleConverterTest {

    @Test
    void reservesSystemAuthorityForExactRealmRoleWithoutDroppingOtherClientRoles() {
        var converter = new SecurityConfig.KeycloakRoleConverter();
        var clientOnly = Jwt.withTokenValue("fixture").header("alg", "none").subject("fixture")
                .claim("realm_access", Map.of("roles", List.of("ROLE_System", "system")))
                .claim("resource_access", Map.of("client", Map.of("roles",
                        List.of("System", "ROLE_System", "service-reader")))).build();
        var clientAuthorities = converter.convert(clientOnly).stream().map(GrantedAuthority::getAuthority).toList();
        assertFalse(clientAuthorities.contains("ROLE_System"));
        assertTrue(clientAuthorities.contains("ROLE_service-reader"));

        var realm = Jwt.withTokenValue("fixture").header("alg", "none").subject("fixture")
                .claim("realm_access", Map.of("roles", List.of("System"))).build();
        assertTrue(converter.convert(realm).stream()
                .anyMatch(authority -> "ROLE_System".equals(authority.getAuthority())));
    }
}
