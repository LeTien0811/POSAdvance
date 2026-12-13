package com.posadvance.platform.membership.internal.dto;

public interface MemberWorkingSpaceProjection {
    String getMembershipType();

    String getMerchantId();

    String getMembershipId();

    String getStoreId();

    String getMembershipScope();

    Boolean getOwner();

    Boolean getMerchantViewAllowed();

    Boolean getBusinessViewAllowed();

    String getMerchantsJson();

    String getStoresJson();
}