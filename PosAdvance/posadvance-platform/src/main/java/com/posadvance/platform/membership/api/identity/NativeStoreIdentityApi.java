package com.posadvance.platform.membership.api.identity;

/** Internal API cho desired state dựa trên phân công Store trực tiếp của Membership. */
public interface NativeStoreIdentityApi {
    void nativeStoreAccepted(String assignmentId, String storeId, String subject, long assignmentVersion);
    void recompute(String subject);
}
