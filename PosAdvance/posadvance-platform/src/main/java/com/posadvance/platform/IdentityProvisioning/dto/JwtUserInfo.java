package com.posadvance.platform.IdentityProvisioning.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JwtUserInfo {
    private String givenName;
    private String familyName;
    private String name;
}
