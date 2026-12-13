package com.posadvance.platform.common.dto;

import java.util.List;

public record JwtUserInfo(
        String subject,
        String givenName,
        String familyName,
        String name,
        String email,
        List<String> role
) {
    public String getName() {
        return name;
    }

    public String getGivenName() {
        return givenName;
    }

    public String getFamilyName() {
        return familyName;
    }

    public String getEmail() {
        return email;
    }

    public List<String> getRole() {
        return role;
    }
}
