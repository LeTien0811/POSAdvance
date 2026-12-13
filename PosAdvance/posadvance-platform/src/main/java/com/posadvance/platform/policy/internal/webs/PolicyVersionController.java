package com.posadvance.platform.policy.internal.webs;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.api.PolicyResolutionApi;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.internal.application.PolicyRevisionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller xử lý các yêu cầu cập nhật và quản lý bản nháp PolicyVersion
 * (PM-02).
 */
@RestController
@RequestMapping("/api/v1/policies")
@Slf4j
@RequiredArgsConstructor
public class PolicyVersionController {

    private final CurrentActorContextProvider currentActorContextProvider;
    private final PolicyRevisionService revisionService;
    private final PolicyResolutionApi policyResolutionApi;

    /**
     * API Chức năng 1 (PM-02): Chỉnh sửa trực tiếp PolicyVersion ở trạng thái
     * DRAFT.
     * PUT /api/v1/policies/{policyId}/versions/{versionId}/draft
     */
    @PutMapping("/{policyId}/versions/{versionId}/draft")
    @RequirePermission(action = PolicyPermission.POLICY_MANAGE, resourceType = "POLICY")
    public ResponseEntity<UpdateVersionDraftResponse> updateDraft(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestBody @Valid UpdateVersionDraftRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy ngữ cảnh Actor hiện tại", HttpStatus.UNAUTHORIZED);
        }

        UpdateVersionDraftResponse response = revisionService.updateDraft(policyId, versionId, request, actor);
        return ResponseEntity.ok(response);
    }

    /**
     * API Chức năng 2 (PM-02): Tạo bản nháp Version mới từ Version đã PUBLISHED.
     * POST /api/v1/policies/{policyId}/versions/from-source
     */
    @PostMapping("/{policyId}/versions/from-source")
    @RequirePermission(action = PolicyPermission.POLICY_MANAGE, resourceType = "POLICY")
    public ResponseEntity<CreateDraftFromVersionResponse> createDraftFromVersion(
            @PathVariable("policyId") UUID policyId,
            @RequestBody @Valid CreateDraftFromVersionRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy ngữ cảnh Actor hiện tại", HttpStatus.UNAUTHORIZED);
        }

        CreateDraftFromVersionResponse response = revisionService.createDraftFromVersion(policyId, request, actor);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * API PM-07: Liệt kê toàn bộ các phiên bản của một PolicyDefinition.
     * GET /api/v1/policies/{policyId}/versions
     */
    @GetMapping("/{policyId}/versions")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<PolicyVersionListResponse> listVersions(@PathVariable("policyId") UUID policyId) {
        validateActorContext();
        PolicyVersionListResponse response = policyResolutionApi.listVersions(policyId);
        return ResponseEntity.ok(response);
    }

    /**
     * API PM-07: Lấy thông tin chi tiết của một PolicyVersion.
     * GET /api/v1/policies/{policyId}/versions/{versionId}
     */
    @GetMapping("/{policyId}/versions/{versionId}")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<PolicyVersionResponse> getVersionDetail(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId) {
        validateActorContext();
        PolicyVersionResponse response = policyResolutionApi.getVersionDetail(policyId, versionId);
        return ResponseEntity.ok(response);
    }

    /**
     * API PM-07: Lấy snapshot lịch sử bất biến (kèm tham số chi tiết) phục vụ
     * replay và kiểm toán.
     * GET /api/v1/policies/{policyId}/versions/{versionId}/snapshot
     */
    @GetMapping("/{policyId}/versions/{versionId}/snapshot")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<PolicyHistoricalSnapshot> getHistoricalSnapshot(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId) {
        validateActorContext();
        PolicyHistoricalSnapshot response = policyResolutionApi.getHistoricalSnapshot(policyId, versionId);
        return ResponseEntity.ok(response);
    }

    /**
     * API PM-07: Tra cứu phiên bản xuất bản có hiệu lực tại một mốc thời gian
     * (PM-07 / PM-09).
     * GET /api/v1/policies/{policyId}/effective-version?at=2026-12-05T00:00:00Z
     */
    @GetMapping("/{policyId}/effective-version")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<EffectivePolicyVersionResult> getEffectiveVersion(
            @PathVariable("policyId") UUID policyId,
            @RequestParam(value = "at", required = false) java.time.Instant at) {
        validateActorContext();
        EffectivePolicyVersionResult response = policyResolutionApi.findEffectivePublishedVersion(policyId, at);
        return ResponseEntity.ok(response);
    }

    /**
     * API PM-07: Tiền kiểm tra tính hợp lệ của lịch hiệu lực Baseline / Temporary.
     * GET
     * /api/v1/policies/{policyId}/versions/{versionId}/schedule-validation?from=...&to=...
     */
    @GetMapping("/{policyId}/versions/{versionId}/schedule-validation")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<PolicyVersionScheduleValidationResult> validateSchedule(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestParam("from") java.time.Instant from,
            @RequestParam(value = "to", required = false) java.time.Instant to) {
        validateActorContext();
        PolicyVersionScheduleValidationResult response = policyResolutionApi.validateSchedule(policyId, versionId, from,
                to);
        return ResponseEntity.ok(response);
    }

    private CurrentActorContext validateActorContext() {
        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null || actor.keycloakUserId() == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }
        return actor;
    }
}
