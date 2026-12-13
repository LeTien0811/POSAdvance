package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.FormulaKey;
import com.posadvance.platform.policy.api.FormulaRegistry;
import com.posadvance.platform.policy.api.FormulaCompatibilityResult;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.PolicyApprovalDecision;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.api.dto.PolicyVersionScheduleValidationResult;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyAuditEvent;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyApprovalHistory;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyApprovalHistoryRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyAuditEventRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyDefinitionRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import com.posadvance.platform.policy.internal.registry.PolicyParameterAssembler;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Service xử lý toàn bộ Workflow phê duyệt chính sách (PM-03):
 * 1. submitForApproval: Gửi bản nháp DRAFT để phê duyệt (chuyển sang PENDING_APPROVAL).
 * 2. approvePolicyVersion: Phê duyệt bản nháp (chuyển sang APPROVED, kiểm tra Maker-Checker & Hash).
 * 3. rejectPolicyVersion: Từ chối bản nháp (chuyển sang REJECTED, kiểm tra Maker-Checker & Hash).
 * 4. getApprovalHistory: Tra cứu lịch sử phê duyệt của một PolicyVersion.
 * 5. publishApproved: Xuất bản phiên bản đã APPROVED (chuyển sang PUBLISHED).
 */
@Service
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings("null")
public class PolicyApprovalService {

    private final PolicyDefinitionRepository definitionRepository;
    private final PolicyVersionRepository versionRepository;
    private final PolicyVersionParameterRepository parameterRepository;
    private final PolicyApprovalHistoryRepository approvalHistoryRepository;
    private final PolicyAuditEventRepository auditEventRepository;
    private final PolicyRuleRegistry ruleRegistry;
    private final PolicyParameterAssembler assembler;
    private final PolicySnapshotHasher hasher;
    private final PolicyAuditWriter auditWriter;
    private final FormulaRegistry formulaRegistry;
    private final PolicyVersionScheduleValidator scheduleValidator;
    private final EntityManager entityManager;

    /**
     * Chức năng A: Gửi duyệt PolicyVersion (DRAFT -> PENDING_APPROVAL).
     */
    @Transactional
    public PolicyApprovalActionResponse submitForApproval(UUID policyId, UUID versionId,
                                                          PolicyApprovalSubmissionRequest request,
                                                          CurrentActorContext actor) {
        if (policyId == null || versionId == null || request == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và quyền sở hữu (SYSTEM vs MERCHANT)
        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId, HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId, HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId, HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ DRAFT mới được Submit
        if (version.getStatus() != PolicyLifecycleStatus.DRAFT) {
            throw new BusinessException("Chỉ được gửi duyệt phiên bản ở trạng thái DRAFT. Trạng thái hiện tại: " + version.getStatus(), HttpStatus.CONFLICT);
        }

        // 4. Kiểm tra expectedRevision chống Lost Update
        if (request.getExpectedRevision() == null || version.getRevision() != request.getExpectedRevision()) {
            throw new BusinessException("Xung đột phiên bản dữ liệu (Revision mismatch: expected "
                    + request.getExpectedRevision() + ", actual " + version.getRevision() + ")", HttpStatus.CONFLICT);
        }

        // 5. Load và validate toàn bộ typed Parameters bằng RuleRegistry
        List<PolicyVersionParameterEntity> rows = parameterRepository.findByVersionIdOrderByParameterKeyAsc(versionId);
        try {
            ruleRegistry.validate(definition.getRuleTypeCode(), version.getParameterSchemaVersion(), assembler.inputFromRows(rows));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Lỗi xác thực tham số trước khi gửi duyệt: " + ex.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY);
        }

        // 5.1 Kiểm tra Formula availability và compatibility nếu có cấu hình Formula
        if (version.getFormulaCode() != null && !version.getFormulaCode().isBlank()
                && version.getFormulaVersion() != null) {
            FormulaKey fKey = new FormulaKey(version.getFormulaCode(), version.getFormulaVersion());
            FormulaCompatibilityResult comp = formulaRegistry.checkCompatibility(
                    fKey, definition.getRuleTypeCode(), version.getParameterSchemaVersion());
            if (!comp.isCompatible()) {
                throw new BusinessException("Lỗi xác thực công thức trước khi gửi duyệt: "
                        + String.join("; ", comp.getViolations()), HttpStatus.UNPROCESSABLE_ENTITY);
            }
        }

        // Finalize the legacy metadata BEFORE hashing the DRAFT snapshot.
        // This text remains a legacy note, not structured or verified legal provenance.
        if (request.getReason() != null && !request.getReason().isBlank()) {
            version.setSourceReference(request.getReason().trim());
        }
        // 6. Tính toán canonical contentHash
        String contentHash = hasher.sha256(definition, version, rows);
        UUID actorId = parseActorUuid(actor);

        // 7. Cập nhật trạng thái sang PENDING_APPROVAL
        Instant now = Instant.now();
        version.setStatus(PolicyLifecycleStatus.PENDING_APPROVAL);
        version.setSubmittedAt(now);
        version.setContentHash(contentHash);
        version.setUpdatedBy(actorId);
        // Kích hoạt Optimistic Lock Increment
        entityManager.lock(version, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        entityManager.flush();

        // 8. Ghi Audit Event (không tạo ApprovalHistory khi submit)
        auditWriter.record(
                policyId,
                versionId,
                actorId,
                "POLICY_VERSION_SUBMITTED",
                request.getReason() != null ? request.getReason() : "Gửi duyệt phiên bản quy tắc"
        );

        return PolicyApprovalActionResponse.builder()
                .policyId(policyId)
                .versionId(versionId)
                .versionNo(version.getVersionNo())
                .revision(version.getRevision())
                .status(version.getStatus().name())
                .contentHash(version.getContentHash())
                .submittedAt(version.getSubmittedAt())
                .message("Gửi duyệt phiên bản quy tắc thành công")
                .build();
    }

    /**
     * Chức năng B: Phê duyệt PolicyVersion (PENDING_APPROVAL -> APPROVED).
     * Bắt buộc kiểm tra Maker-Checker và Content Hash.
     */
    @Transactional
    public PolicyApprovalActionResponse approvePolicyVersion(UUID policyId, UUID versionId,
                                                             PolicyApprovalDecisionRequest request,
                                                             CurrentActorContext actor) {
        if (policyId == null || versionId == null || request == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và phân quyền sở hữu
        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId, HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId, HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId, HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ PENDING_APPROVAL mới được Approve
        if (version.getStatus() != PolicyLifecycleStatus.PENDING_APPROVAL) {
            throw new BusinessException("Chỉ được phê duyệt phiên bản ở trạng thái PENDING_APPROVAL. Trạng thái hiện tại: " + version.getStatus(), HttpStatus.CONFLICT);
        }

        // 4. Kiểm tra expectedRevision
        if (request.getExpectedRevision() == null || version.getRevision() != request.getExpectedRevision()) {
            throw new BusinessException("Xung đột phiên bản dữ liệu (Revision mismatch: expected "
                    + request.getExpectedRevision() + ", actual " + version.getRevision() + ")", HttpStatus.CONFLICT);
        }

        UUID currentActorId = parseActorUuid(actor);

        // 5. Kiểm tra quy tắc độc lập Maker–Checker
        checkMakerChecker(version, currentActorId);

        // 6. Tính toán lại canonical Content Hash và đối chiếu
        List<PolicyVersionParameterEntity> rows = parameterRepository.findByVersionIdOrderByParameterKeyAsc(versionId);
        String computedHash = hasher.sha256(definition, version, rows);

        if (!hashesMatch(computedHash, version.getContentHash())) {
            throw new BusinessException("CONTENT_HASH_CHANGED: Nội dung phiên bản đã bị thay đổi so với bản chụp khi gửi duyệt", HttpStatus.CONFLICT);
        }

        if (!hashesMatch(computedHash, request.getExpectedContentHash())) {
            throw new BusinessException("CONTENT_HASH_MISMATCH: Hash gửi lên không khớp với nội dung thực tế của phiên bản", HttpStatus.CONFLICT);
        }

        // 7. Cập nhật trạng thái sang APPROVED
        Instant now = Instant.now();
        version.setStatus(PolicyLifecycleStatus.APPROVED);
        version.setApprovedAt(now);
        version.setUpdatedBy(currentActorId);

        // 8. INSERT PolicyApprovalHistory
        PolicyApprovalHistory history = PolicyApprovalHistory.builder()
                .id(UUID.randomUUID())
                .versionId(versionId)
                .actorId(currentActorId)
                .decision(PolicyApprovalDecision.APPROVED)
                .reason(request.getReason())
                .approvedContentHash(computedHash)
                .decidedAt(now)
                .build();
        approvalHistoryRepository.save(history);

        // Kích hoạt Optimistic Lock Increment
        entityManager.lock(version, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        entityManager.flush();

        // 9. Ghi Audit Event
        auditWriter.record(
                policyId,
                versionId,
                currentActorId,
                "POLICY_VERSION_APPROVED",
                request.getReason() != null ? request.getReason() : "Phê duyệt phiên bản quy tắc"
        );

        return PolicyApprovalActionResponse.builder()
                .policyId(policyId)
                .versionId(versionId)
                .versionNo(version.getVersionNo())
                .revision(version.getRevision())
                .status(version.getStatus().name())
                .contentHash(computedHash)
                .submittedAt(version.getSubmittedAt())
                .approvedAt(version.getApprovedAt())
                .message("Phê duyệt phiên bản quy tắc thành công")
                .build();
    }

    /**
     * Chức năng C: Từ chối PolicyVersion (PENDING_APPROVAL -> REJECTED).
     * Lý do từ chối là BẮT BUỘC. Bắt buộc kiểm tra Maker-Checker và Content Hash.
     */
    @Transactional
    public PolicyApprovalActionResponse rejectPolicyVersion(UUID policyId, UUID versionId,
                                                             PolicyApprovalDecisionRequest request,
                                                             CurrentActorContext actor) {
        if (policyId == null || versionId == null || request == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // Lý do từ chối là bắt buộc
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new BusinessException("Lý do từ chối là bắt buộc", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và phân quyền sở hữu
        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId, HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId, HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId, HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ PENDING_APPROVAL mới được Reject
        if (version.getStatus() != PolicyLifecycleStatus.PENDING_APPROVAL) {
            throw new BusinessException("Chỉ được từ chối phiên bản ở trạng thái PENDING_APPROVAL. Trạng thái hiện tại: " + version.getStatus(), HttpStatus.CONFLICT);
        }

        // 4. Kiểm tra expectedRevision
        if (request.getExpectedRevision() == null || version.getRevision() != request.getExpectedRevision()) {
            throw new BusinessException("Xung đột phiên bản dữ liệu (Revision mismatch: expected "
                    + request.getExpectedRevision() + ", actual " + version.getRevision() + ")", HttpStatus.CONFLICT);
        }

        UUID currentActorId = parseActorUuid(actor);

        // 5. Kiểm tra Maker–Checker
        checkMakerChecker(version, currentActorId);

        // 6. Tính toán lại canonical Content Hash và đối chiếu
        List<PolicyVersionParameterEntity> rows = parameterRepository.findByVersionIdOrderByParameterKeyAsc(versionId);
        String computedHash = hasher.sha256(definition, version, rows);

        if (!hashesMatch(computedHash, version.getContentHash())) {
            throw new BusinessException("CONTENT_HASH_CHANGED: Nội dung phiên bản đã bị thay đổi so với bản chụp khi gửi duyệt", HttpStatus.CONFLICT);
        }

        if (!hashesMatch(computedHash, request.getExpectedContentHash())) {
            throw new BusinessException("CONTENT_HASH_MISMATCH: Hash gửi lên không khớp với nội dung thực tế của phiên bản", HttpStatus.CONFLICT);
        }

        // 7. Cập nhật trạng thái sang REJECTED (không ghi approvedAt)
        Instant now = Instant.now();
        version.setStatus(PolicyLifecycleStatus.REJECTED);
        version.setUpdatedBy(currentActorId);

        // 8. INSERT PolicyApprovalHistory với decision=REJECTED
        PolicyApprovalHistory history = PolicyApprovalHistory.builder()
                .id(UUID.randomUUID())
                .versionId(versionId)
                .actorId(currentActorId)
                .decision(PolicyApprovalDecision.REJECTED)
                .reason(request.getReason().trim())
                .approvedContentHash(computedHash)
                .decidedAt(now)
                .build();
        approvalHistoryRepository.save(history);

        // Kích hoạt Optimistic Lock Increment
        entityManager.lock(version, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        entityManager.flush();

        // 9. Ghi Audit Event
        auditWriter.record(
                policyId,
                versionId,
                currentActorId,
                "POLICY_VERSION_REJECTED",
                request.getReason().trim()
        );

        return PolicyApprovalActionResponse.builder()
                .policyId(policyId)
                .versionId(versionId)
                .versionNo(version.getVersionNo())
                .revision(version.getRevision())
                .status(version.getStatus().name())
                .contentHash(computedHash)
                .submittedAt(version.getSubmittedAt())
                .message("Từ chối phiên bản quy tắc thành công")
                .build();
    }

    /**
     * Chức năng D: Tra cứu lịch sử phê duyệt của một PolicyVersion.
     * Chặn truy cập chéo giữa các Merchant.
     */
    @Transactional(readOnly = true)
    public PolicyApprovalHistoryResponse getApprovalHistory(UUID policyId, UUID versionId,
                                                            CurrentActorContext actor) {
        if (policyId == null || versionId == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và phân quyền sở hữu
        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId, HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId, HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId, HttpStatus.BAD_REQUEST);
        }

        // 3. Truy vấn lịch sử phê duyệt theo thời gian giảm dần
        List<PolicyApprovalHistory> historyList = approvalHistoryRepository.findByVersionIdOrderByDecidedAtDesc(versionId);

        List<PolicyApprovalHistoryItemResponse> items = historyList.stream()
                .map(h -> PolicyApprovalHistoryItemResponse.builder()
                        .approvalId(h.getId())
                        .decision(h.getDecision().name())
                        .decidedBy(h.getActorId())
                        .decidedAt(h.getDecidedAt())
                        .reason(h.getReason())
                        .approvedContentHash(h.getApprovedContentHash())
                        .build())
                .toList();

        return PolicyApprovalHistoryResponse.builder()
                .versionId(versionId)
                .items(items)
                .build();
    }

    /**
     * Chức năng E: Xuất bản phiên bản quy tắc đã được APPROVED (APPROVED -> PUBLISHED).
     */
    @Transactional
    public PolicyApprovalActionResponse publishApproved(UUID policyId, UUID versionId,
                                                        PolicyPublicationRequest request,
                                                        CurrentActorContext actor) {
        if (policyId == null || versionId == null || request == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và quyền sở hữu (Kèm Pessimistic Write Lock đồng bộ Publication)
        PolicyDefinition definition = definitionRepository.findByIdWithLock(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId, HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId, HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId, HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ version đã APPROVED mới được Publish
        if (version.getStatus() != PolicyLifecycleStatus.APPROVED) {
            throw new BusinessException("APPROVAL_REQUIRED: Chỉ phiên bản đã APPROVED mới được phép xuất bản. Trạng thái hiện tại: " + version.getStatus(), HttpStatus.CONFLICT);
        }

        // 4. Kiểm tra expectedRevision
        if (request.getExpectedRevision() == null || version.getRevision() != request.getExpectedRevision()) {
            throw new BusinessException("Xung đột phiên bản dữ liệu (Revision mismatch: expected "
                    + request.getExpectedRevision() + ", actual " + version.getRevision() + ")", HttpStatus.CONFLICT);
        }

        // 5. Kiểm tra tính toàn vẹn Content Hash
        List<PolicyVersionParameterEntity> rows = parameterRepository.findByVersionIdOrderByParameterKeyAsc(versionId);
        String computedHash = hasher.sha256(definition, version, rows);

        if (!hashesMatch(computedHash, version.getContentHash())) {
            throw new BusinessException("CONTENT_HASH_CHANGED: Nội dung phiên bản đã bị thay đổi so với thời điểm phê duyệt", HttpStatus.CONFLICT);
        }

        if (!hashesMatch(computedHash, request.getExpectedContentHash())) {
            throw new BusinessException("CONTENT_HASH_MISMATCH: Hash gửi lên không khớp với nội dung thực tế", HttpStatus.CONFLICT);
        }

        // 6. Đối chiếu với quyết định APPROVE tương ứng trong ApprovalHistory
        List<PolicyApprovalHistory> historyList = approvalHistoryRepository.findByVersionIdOrderByDecidedAtDesc(versionId);
        if (historyList.isEmpty() || historyList.get(0).getDecision() != PolicyApprovalDecision.APPROVED
                || !hashesMatch(computedHash, historyList.get(0).getApprovedContentHash())) {
            throw new BusinessException("APPROVED_HASH_MISMATCH: Không tìm thấy bản ghi phê duyệt hợp lệ khớp với nội dung hiện tại", HttpStatus.CONFLICT);
        }

        // 7. Thẩm định Parameter Schema (PM-13), Formula (PM-08) và Lịch hiệu lực Baseline/Temporary (PM-07)
        try {
            ruleRegistry.validate(definition.getRuleTypeCode(), version.getParameterSchemaVersion(), assembler.inputFromRows(rows));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Lỗi tham số quy tắc không hợp lệ khi xuất bản: " + ex.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY);
        }

        if (version.getFormulaCode() != null && !version.getFormulaCode().isBlank()
                && version.getFormulaVersion() != null) {
            FormulaKey fKey = new FormulaKey(version.getFormulaCode(), version.getFormulaVersion());
            FormulaCompatibilityResult comp = formulaRegistry.checkCompatibility(
                    fKey, definition.getRuleTypeCode(), version.getParameterSchemaVersion());
            if (!comp.isCompatible()) {
                throw new BusinessException("Lỗi công thức không tương thích khi xuất bản: "
                        + String.join("; ", comp.getViolations()), HttpStatus.UNPROCESSABLE_ENTITY);
            }
        }

        PolicyVersionScheduleValidationResult schedResult = scheduleValidator.validate(
                policyId, versionId, version.getEffectiveFrom(), version.getEffectiveTo());
        if (!schedResult.isValid()) {
            throw new BusinessException("POLICY_PUBLICATION_CONFLICT: "
                    + String.join("; ", schedResult.getViolations()), HttpStatus.CONFLICT);
        }

        // 8. Cập nhật trạng thái sang PUBLISHED
        Instant now = Instant.now();
        UUID actorId = parseActorUuid(actor);
        version.setStatus(PolicyLifecycleStatus.PUBLISHED);
        version.setPublishedAt(now);
        version.setUpdatedBy(actorId);

        // Kích hoạt Optimistic Lock Increment
        entityManager.lock(version, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        entityManager.flush();

        // 9. Ghi Audit Event
        auditWriter.record(
                policyId,
                versionId,
                actorId,
                "POLICY_VERSION_PUBLISHED",
                "Xuất bản phiên bản quy tắc"
        );

        return PolicyApprovalActionResponse.builder()
                .policyId(policyId)
                .versionId(versionId)
                .versionNo(version.getVersionNo())
                .revision(version.getRevision())
                .status(version.getStatus().name())
                .contentHash(computedHash)
                .submittedAt(version.getSubmittedAt())
                .approvedAt(version.getApprovedAt())
                .publishedAt(version.getPublishedAt())
                .effectiveFrom(version.getEffectiveFrom())
                .effectiveTo(version.getEffectiveTo())
                .message("Xuất bản phiên bản quy tắc thành công")
                .build();
    }

    /**
     * Quy tắc Maker–Checker: Người duyệt không được phép là người từng tạo, sửa, hoặc gửi duyệt phiên bản này.
     */
    private void checkMakerChecker(PolicyVersion version, UUID currentActorId) {
        if (currentActorId == null) {
            throw new BusinessException("Không thể xác định danh tính Actor để kiểm tra Maker-Checker", HttpStatus.FORBIDDEN);
        }

        // 1. Kiểm tra createdBy trên PolicyVersion
        if (version.getCreatedBy() != null && version.getCreatedBy().equals(currentActorId)) {
            throw new BusinessException("SELF_APPROVAL_DENIED: Vi phạm quy tắc Maker-Checker: Người tạo phiên bản (createdBy="
                    + currentActorId + ") không được phép tự phê duyệt hoặc từ chối", HttpStatus.CONFLICT);
        }

        // 2. Kiểm tra updatedBy trên PolicyVersion
        if (version.getUpdatedBy() != null && version.getUpdatedBy().equals(currentActorId)) {
            throw new BusinessException("SELF_APPROVAL_DENIED: Vi phạm quy tắc Maker-Checker: Người chỉnh sửa phiên bản (updatedBy="
                    + currentActorId + ") không được phép tự phê duyệt hoặc từ chối", HttpStatus.CONFLICT);
        }

        // 3. Kiểm tra toàn bộ lịch sử PolicyAuditEvent của version này
        List<PolicyAuditEvent> auditEvents = auditEventRepository.findByVersionIdOrderByOccurredAtDesc(version.getId());
        for (PolicyAuditEvent event : auditEvents) {
            if (event.getActorId() != null && event.getActorId().equals(currentActorId)) {
                String eventType = event.getEventType();
                if ("POLICY_CREATED".equalsIgnoreCase(eventType)
                        || "POLICY_DRAFT_UPDATED".equalsIgnoreCase(eventType)
                        || "POLICY_VERSION_DRAFT_CREATED".equalsIgnoreCase(eventType)
                        || "POLICY_VERSION_SUBMITTED".equalsIgnoreCase(eventType)
                        || "POLICY_SUBMITTED".equalsIgnoreCase(eventType)) {
                    throw new BusinessException("SELF_APPROVAL_DENIED: Vi phạm quy tắc Maker-Checker: Người phê duyệt ("
                            + currentActorId + ") đã từng tham gia thao tác '" + eventType + "' trên phiên bản này và không được quyền tự phê duyệt/từ chối", HttpStatus.CONFLICT);
                }
            }
        }
    }

    private void verifyActorOwnership(PolicyDefinition definition, CurrentActorContext actor) {
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor (Unauthenticated)", HttpStatus.UNAUTHORIZED);
        }
        PolicyOwnerScope ownerScope = definition.getOwnerScope();
        if (ownerScope == null) {
            throw new BusinessException("PolicyDefinition thiếu ownerScope", HttpStatus.INTERNAL_SERVER_ERROR);
        }

        String actorScope = actor.membershipScope();
        if (ownerScope == PolicyOwnerScope.SYSTEM) {
            if (actorScope == null || !PolicyOwnerScope.SYSTEM.name().equalsIgnoreCase(actorScope)) {
                throw new BusinessException("Chỉ người dùng có quyền SYSTEM mới được thao tác trên Policy hệ thống", HttpStatus.FORBIDDEN);
            }
        } else if (ownerScope == PolicyOwnerScope.MERCHANT) {
            UUID definitionOwnerId = definition.getOwnerId();
            if (definitionOwnerId == null) {
                throw new BusinessException("Chính sách Merchant thiếu ownerId", HttpStatus.INTERNAL_SERVER_ERROR);
            }
            String actorMerchantId = actor.merchantId();
            if (actorMerchantId == null || actorMerchantId.isBlank()) {
                throw new BusinessException("Actor không thuộc Merchant nào", HttpStatus.FORBIDDEN);
            }
            UUID parsedActorMerchantId;
            try {
                parsedActorMerchantId = UUID.fromString(actorMerchantId.trim());
            } catch (Exception ex) {
                throw new BusinessException("merchantId của Actor không đúng định dạng UUID: " + actorMerchantId, HttpStatus.FORBIDDEN);
            }
            if (!definitionOwnerId.equals(parsedActorMerchantId)) {
                throw new BusinessException("Bạn không có quyền thao tác trên chính sách của Merchant khác (Cross-Merchant Denied)", HttpStatus.FORBIDDEN);
            }
        } else {
            throw new BusinessException("Phạm vi sở hữu không được hỗ trợ: " + ownerScope, HttpStatus.FORBIDDEN);
        }
    }

    private UUID parseActorUuid(CurrentActorContext actor) {
        if (actor == null) {
            return null;
        }
        if (actor.keycloakUserId() != null && !actor.keycloakUserId().isBlank()) {
            try {
                return UUID.fromString(actor.keycloakUserId().trim());
            } catch (Exception ignored) {
            }
        }
        if (actor.membershipId() != null && !actor.membershipId().isBlank()) {
            try {
                return UUID.fromString(actor.membershipId().trim());
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private boolean hashesMatch(String hash1, String hash2) {
        if (hash1 == null || hash2 == null) {
            return false;
        }
        String h1 = hash1.trim().toLowerCase();
        String h2 = hash2.trim().toLowerCase();
        if (h1.startsWith("sha256:")) {
            h1 = h1.substring(7);
        }
        if (h2.startsWith("sha256:")) {
            h2 = h2.substring(7);
        }
        return h1.equals(h2);
    }

    private static boolean overlaps(Instant aStart, Instant aEnd, Instant bStart, Instant bEnd) {
        return (aEnd == null || bStart == null || aEnd.isAfter(bStart)) &&
                (bEnd == null || aStart == null || bEnd.isAfter(aStart));
    }
}
