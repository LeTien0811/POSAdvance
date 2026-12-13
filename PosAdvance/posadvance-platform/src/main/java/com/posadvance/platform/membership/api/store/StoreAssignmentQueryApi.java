package com.posadvance.platform.membership.api.store;

import java.util.List;

public interface StoreAssignmentQueryApi {
    /** Kiểm tra liên kết, không xác nhận trạng thái làm việc hoặc quyền sở hữu Store. */
    boolean isAssignmentOfSubject(String assignmentId, String storeId, String subject);
    
    String storeAssignmentIdentity(String assignmentId);

    /** Store assignment trực tiếp của người đăng nhập, không bao gồm Store được phân công qua Merchant. */
    List<String> findCurrentWorkingStoreIds();
}
