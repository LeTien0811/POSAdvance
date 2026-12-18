package com.posadvance.platform.authorization.api.permission;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.common.context.CurrentActorContext;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PermissionQueryApi {
    /**
     * Chỉ đọc quyền có hiệu lực của actor hiện tại; không quyết định quyền trên tài
     * nguyên cụ thể.
     */
    List<PermissionsResponse> findOwnActivePermissions(CurrentActorContext actor);

    /**
     * Chỉ dùng cho người tham gia Workflow lấy từ yêu cầu đã được xác thực và lưu
     * lại.
     */
    List<PermissionsResponse> findWorkflowActivePermissions(CurrentActorContext actor);

    /**
     * Catalog chọn quyền cho Role: chỉ trả permission delegable, không system-only,
     * trong phạm vi actor và (nếu có) phù hợp roleScope của Role đích.
     * Caller phải kiểm tra permission cho chức năng sử dụng catalog.
     */
    Page<PermissionsResponse> search(String keyword, String roleScope, Pageable pageable);

    /** Directory permission theo cấp ADMIN/CUSTOMER cho System Portal. */
    Page<PermissionsResponse> searchByLevel(String keyword, String level, Pageable pageable);
}
