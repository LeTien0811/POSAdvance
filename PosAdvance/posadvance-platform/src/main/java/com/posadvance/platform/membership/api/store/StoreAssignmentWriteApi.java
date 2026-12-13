package com.posadvance.platform.membership.api.store;

public interface StoreAssignmentWriteApi {

    /** Caller phải gắn Role hợp lệ và cập nhật lời mời trong cùng transaction đã phê duyệt. */
    String activateStoreAssignment(String subject, String storeId, String issuerAssignmentId, String invitationId,
            String token);
    
    long terminateStoreAssignment(String assignmentId, String storeId, long expectedVersion);
}
