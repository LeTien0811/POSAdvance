package com.example.IdentityProvisioningService.dto;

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
