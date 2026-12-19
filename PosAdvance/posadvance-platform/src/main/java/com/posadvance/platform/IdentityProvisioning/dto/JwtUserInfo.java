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

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public JwtUserInfo() {}
    public JwtUserInfo(String givenName, String familyName, String name) {
        this.givenName = givenName;
        this.familyName = familyName;
        this.name = name;
    }
    public String getGivenName() { return givenName; }
    public void setGivenName(String givenName) { this.givenName = givenName; }
    public String getFamilyName() { return familyName; }
    public void setFamilyName(String familyName) { this.familyName = familyName; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

}
