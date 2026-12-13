package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.policy.api.dto.PolicyVersionScheduleValidationResult;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Validator chuyên biệt kiểm tra lịch hiệu lực Baseline và Temporary của PolicyVersion (PM-07).
 * - Baseline: effectiveTo = NULL, duy nhất tối đa 1 Baseline được PUBLISHED trong 1 PolicyDefinition.
 * - Temporary: bắt buộc có cả effectiveFrom và effectiveTo, áp dụng khoảng nửa mở [effectiveFrom, effectiveTo).
 * - Không cho phép hai Temporary chồng lấn nhau.
 * - Cho phép Baseline và Temporary cùng PUBLISHED (Temporary được ưu tiên trong khoảng của nó).
 * - Cho phép hai Temporary tiếp nối sát nhau (contiguous).
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PolicyVersionScheduleValidator {

    private final PolicyVersionRepository versionRepository;

    public PolicyVersionScheduleValidationResult validate(
            UUID policyId,
            UUID targetVersionId,
            Instant effectiveFrom,
            Instant effectiveTo) {

        List<String> violations = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (policyId == null) {
            violations.add("policyId không được để trống");
            return PolicyVersionScheduleValidationResult.invalid("UNKNOWN", violations);
        }

        String kind = (effectiveTo == null) ? "BASELINE" : "TEMPORARY";

        // 1. Kiểm tra effectiveFrom bắt buộc cho cả hai loại
        if (effectiveFrom == null) {
            violations.add("INVALID_EFFECTIVE_PERIOD: effectiveFrom không được để trống");
        }

        // 2. Tải danh sách tất cả các phiên bản đã PUBLISHED của PolicyDefinition này
        List<PolicyVersion> publishedList = versionRepository.findByPolicyIdAndStatus(
                policyId, PolicyLifecycleStatus.PUBLISHED);

        if ("BASELINE".equals(kind)) {
            // Kiểm tra quy tắc Baseline: Chỉ được phép có tối đa 1 Baseline được PUBLISHED
            for (PolicyVersion v : publishedList) {
                if (targetVersionId != null && targetVersionId.equals(v.getId())) {
                    continue; // Bỏ qua chính nó
                }
                if (v.getEffectiveTo() == null) {
                    violations.add("BASELINE_ALREADY_EXISTS: Chính sách đã có phiên bản Baseline xuất bản (v"
                            + v.getVersionNo() + "). Mô hình V1 chỉ cho phép tối đa một Baseline duy nhất.");
                }
            }
        } else {
            // Kiểm tra quy tắc Temporary
            if (effectiveFrom != null && !effectiveTo.isAfter(effectiveFrom)) {
                violations.add("INVALID_EFFECTIVE_PERIOD: effectiveTo (" + effectiveTo
                        + ") phải sau thời điểm effectiveFrom (" + effectiveFrom + ")");
            }

            // Kiểm tra chồng lấn giữa các Temporary: [fromA, toA) và [fromB, toB)
            if (effectiveFrom != null && effectiveTo != null) {
                for (PolicyVersion other : publishedList) {
                    if (targetVersionId != null && targetVersionId.equals(other.getId())) {
                        continue;
                    }
                    if (other.getEffectiveTo() != null && other.getEffectiveFrom() != null) {
                        if (isTemporaryOverlapping(effectiveFrom, effectiveTo,
                                other.getEffectiveFrom(), other.getEffectiveTo())) {
                            violations.add("TEMPORARY_VERSION_OVERLAP: Khoảng thời gian hiệu lực ["
                                    + effectiveFrom + ", " + effectiveTo + ") bị chồng lấn với phiên bản Temporary xuất bản v"
                                    + other.getVersionNo() + " [" + other.getEffectiveFrom() + ", " + other.getEffectiveTo() + ").");
                        }
                    }
                }
            }

            // Kiểm tra cảnh báo sự tồn tại của Baseline để tự động quay về (fallback)
            boolean hasBaseline = publishedList.stream()
                    .anyMatch(v -> v.getEffectiveTo() == null && (targetVersionId == null || !targetVersionId.equals(v.getId())));
            if (!hasBaseline) {
                warnings.add("BASELINE_NOT_AVAILABLE: Chính sách chưa có phiên bản Baseline xuất bản. Khi Temporary này hết hạn, hệ thống sẽ không có Baseline để tự động quay về.");
            }
        }

        if (violations.isEmpty()) {
            PolicyVersionScheduleValidationResult result = PolicyVersionScheduleValidationResult.valid(kind);
            result.setWarnings(warnings);
            return result;
        } else {
            PolicyVersionScheduleValidationResult result = PolicyVersionScheduleValidationResult.invalid(kind, violations);
            result.setWarnings(warnings);
            return result;
        }
    }

    /**
     * Kiểm tra hai khoảng thời gian nửa mở [fromA, toA) và [fromB, toB) có chồng lấn nhau không.
     * Overlap iff (fromA < toB && toA > fromB).
     * Hai khoảng tiếp nối sát nhau (ví dụ toA == fromB) sẽ KHÔNG chồng lấn (hợp lệ).
     */
    public boolean isTemporaryOverlapping(Instant fromA, Instant toA, Instant fromB, Instant toB) {
        if (fromA == null || toA == null || fromB == null || toB == null) {
            return false;
        }
        return fromA.isBefore(toB) && toA.isAfter(fromB);
    }
}
