package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Public Java API: PM-09 context resolution and existing PM-07 management timeline/history reads.
 * resolve verifies execution context; management methods retain their original ownership checks.
 */
public interface PolicyResolutionApi {

    /**
     * PM-09 LIVE resolution from an authorized domain context. Read-only, no formula
     * execution. Existing PM-07 management methods below retain their access checks.
     */
    PolicyResolutionResponse resolve(PolicyResolutionRequest request);

    /**
     * Tra cứu phiên bản PUBLISHED có hiệu lực tại một thời điểm (effectiveAt) cho một PolicyDefinition cụ thể.
     * Áp dụng quy tắc ưu tiên:
     * 1. Tìm phiên bản TEMPORARY hợp lệ trong khoảng [effectiveFrom, effectiveTo).
     * 2. Nếu không có TEMPORARY, tự động quay về phiên bản BASELINE hợp lệ (effectiveTo = NULL).
     * 3. Báo lỗi xung đột nếu phát hiện nhiều hơn 1 phiên bản cùng mức ưu tiên (Ambiguous).
     */
    EffectivePolicyVersionResult findEffectivePublishedVersion(UUID policyId, Instant effectiveAt);

    /**
     * Tra cứu snapshot lịch sử bất biến của một PolicyVersion (kèm toàn bộ tham số tĩnh đã lưu).
     * Phục vụ audit, đối soát và replay giao dịch lịch sử.
     */
    PolicyHistoricalSnapshot getHistoricalSnapshot(UUID policyId, UUID versionId);

    /**
     * Liệt kê toàn bộ các phiên bản của một PolicyDefinition (sắp xếp versionNo giảm dần).
     */
    PolicyVersionListResponse listVersions(UUID policyId);

    /**
     * Lấy thông tin chi tiết của một PolicyVersion cụ thể.
     */
    PolicyVersionResponse getVersionDetail(UUID policyId, UUID versionId);

    /**
     * Kiểm tra tính hợp lệ của lịch hiệu lực Baseline / Temporary cho một Version trước khi gửi duyệt hoặc xuất bản.
     */
    PolicyVersionScheduleValidationResult validateSchedule(
            UUID policyId,
            UUID versionId,
            Instant effectiveFrom,
            Instant effectiveTo
    );
}
