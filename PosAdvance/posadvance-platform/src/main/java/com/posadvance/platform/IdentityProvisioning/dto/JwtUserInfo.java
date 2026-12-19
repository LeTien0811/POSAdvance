package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Objects;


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


    // equals/hashCode/toString tường minh thay phần @Data của Lombok sinh tự động.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        JwtUserInfo other = (JwtUserInfo) o;
        return Objects.equals(givenName, other.givenName) && Objects.equals(familyName, other.familyName) && Objects.equals(name, other.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(givenName, familyName, name);
    }

    @Override
    public String toString() {
        return "JwtUserInfo(" + "givenName=" + givenName + ", familyName=" + familyName + ", name=" + name + ")";
    }
}
