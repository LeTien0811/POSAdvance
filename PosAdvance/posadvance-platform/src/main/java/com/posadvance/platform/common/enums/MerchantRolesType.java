package com.posadvance.platform.common.enums;

import java.util.Set;

import lombok.Getter;

@Getter
public enum MerchantRolesType {

    BUSINESS_OWNER("BUSINESS_OWNER", MembershipScope.BUSINESS),

    BUSINESS_STAFF("BUSINESS_STAFF", MembershipScope.BUSINESS),

    MERCHANT_OWNER("MERCHANT_OWNER", MembershipScope.MERCHANT),

    MERCHANT_STAFF(
            "MERCHANT_STAFF",
            MembershipScope.MERCHANT,
            MembershipScope.STORE
        ),

    SYSTEM_MANAGER("SYSTEM_MANAGER", MembershipScope.SYSTEM),

    SYSTEM_STAFF("SYSTEM_STAFF", MembershipScope.SYSTEM);

    private final String roleName;

    private final Set<MembershipScope> allowedScopes;

    MerchantRolesType(
            String roleName,
            MembershipScope... scopes) {
        this.roleName = roleName;
        this.allowedScopes = Set.of(scopes);
    }

    public boolean supportsScope(MembershipScope scope) {
        return scope != null && allowedScopes.contains(scope);
    }
}
