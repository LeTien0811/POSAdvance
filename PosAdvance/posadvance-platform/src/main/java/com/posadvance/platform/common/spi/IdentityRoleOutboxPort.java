package com.posadvance.platform.common.spi;
/** Trusted source-owned adapter; must be called in the transaction saving the active Membership. */
public interface IdentityRoleOutboxPort {
    void nativeStoreAccepted(String membershipId,String storeId,String keycloakUserId,long membershipVersion);
}
