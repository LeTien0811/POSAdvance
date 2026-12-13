package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.enums.RoleScope;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.PolicyResolutionApi;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyDefinitionRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import com.posadvance.platform.policy.internal.resolution.PolicyContextResolutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Service triển khai Public API PolicyResolutionApi (PM-07).
 * - Tra cứu phiên bản PUBLISHED có hiệu lực theo cơ chế ưu tiên: Temporary ->
 * Fallback Baseline.
 * - Tra cứu Snapshot lịch sử bất biến cho Audit và Replay.
 * - Quản lý danh sách và chi tiết các phiên bản theo PolicyDefinition.
 * - Kiểm tra tính hợp lệ của lịch hiệu lực Baseline / Temporary.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyScheduleService implements PolicyResolutionApi {

    private final PolicyDefinitionRepository definitionRepository;
    private final PolicyVersionRepository versionRepository;
    private final PolicyVersionParameterRepository parameterRepository;
    private final PolicyVersionScheduleValidator scheduleValidator;
    private final CurrentActorContextProvider actorContextProvider;
    private final PolicyPublishedVersionSelector publishedSelector;
    private final PolicyContextResolutionService contextResolver;

    @Override
    public PolicyResolutionResponse resolve(PolicyResolutionRequest request) {
        return contextResolver.resolve(request);
    }

    @Override
    @Transactional(readOnly = true)
    public EffectivePolicyVersionResult findEffectivePublishedVersion(UUID policyId, Instant effectiveAt) {
        if (policyId == null) {
            throw new BusinessException("policyId không được để trống", HttpStatus.BAD_REQUEST);
        }

        Instant checkTime = (effectiveAt != null) ? effectiveAt : Instant.now();

        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));

        verifyActorOwnership(definition);

        PolicyVersion selected = publishedSelector.select(policyId, checkTime,
                versionRepository.findByPolicyIdAndStatus(policyId, PolicyLifecycleStatus.PUBLISHED));
        return toEffectiveResult(selected, selected.getEffectiveTo() == null ? "BASELINE" : "TEMPORARY");
    }

    @Override
    @Transactional(readOnly = true)
    public PolicyHistoricalSnapshot getHistoricalSnapshot(UUID policyId, UUID versionId) {
        if (policyId == null || versionId == null) {
            throw new BusinessException("policyId và versionId không được để trống", HttpStatus.BAD_REQUEST);
        }

        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));

        verifyActorOwnership(definition);

        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId,
                        HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId,
                    HttpStatus.BAD_REQUEST);
        }

        // Đọc toàn bộ tham số tĩnh đã lưu của đúng versionId này
        List<PolicyVersionParameterEntity> rows = parameterRepository.findByVersionIdOrderByParameterKeyAsc(versionId);

        List<ParameterDraftInput> paramDrafts = rows.stream()
                .map(r -> ParameterDraftInput.builder()
                        .parameterKey(r.getParameterKey())
                        .valueDecimal(r.getValueDecimal())
                        .valueBoolean(r.getValueBoolean())
                        .valueText(r.getValueText())
                        .valueUnit(r.getValueUnit())
                        .build())
                .toList();

        String kind = (version.getEffectiveTo() == null) ? "BASELINE" : "TEMPORARY";

        return PolicyHistoricalSnapshot.builder()
                .policyId(definition.getId())
                .policyCode(definition.getPolicyCode())
                .ruleTypeCode(definition.getRuleTypeCode())
                .versionId(version.getId())
                .versionNo(version.getVersionNo())
                .status(version.getStatus().name())
                .versionKind(kind)
                .revision(version.getRevision())
                .parameterSchemaVersion(version.getParameterSchemaVersion())
                .formulaCode(version.getFormulaCode())
                .formulaVersion(version.getFormulaVersion())
                .contentHash(version.getContentHash())
                .effectiveFrom(version.getEffectiveFrom())
                .effectiveTo(version.getEffectiveTo())
                .publishedAt(version.getPublishedAt())
                .createdBy(version.getCreatedBy())
                .updatedBy(version.getUpdatedBy())
                .basedOnSourceVersionId(version.getBasedOnSourceVersionId())
                .sourceReference(version.getSourceReference())
                .parameters(paramDrafts)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PolicyVersionListResponse listVersions(UUID policyId) {
        if (policyId == null) {
            throw new BusinessException("policyId không được để trống", HttpStatus.BAD_REQUEST);
        }

        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));

        verifyActorOwnership(definition);

        List<PolicyVersion> versions = versionRepository.findByPolicyIdOrderByVersionNoDesc(policyId);

        List<PolicyVersionResponse> responseList = versions.stream()
                .map(this::toVersionResponse)
                .toList();

        return PolicyVersionListResponse.builder()
                .policyId(policyId)
                .versions(responseList)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PolicyVersionResponse getVersionDetail(UUID policyId, UUID versionId) {
        if (policyId == null || versionId == null) {
            throw new BusinessException("policyId và versionId không được để trống", HttpStatus.BAD_REQUEST);
        }

        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));

        verifyActorOwnership(definition);

        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId,
                        HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId,
                    HttpStatus.BAD_REQUEST);
        }

        return toVersionResponse(version);
    }

    @Override
    public PolicyVersionScheduleValidationResult validateSchedule(
            UUID policyId,
            UUID versionId,
            Instant effectiveFrom,
            Instant effectiveTo) {
        return scheduleValidator.validate(policyId, versionId, effectiveFrom, effectiveTo);
    }

    private EffectivePolicyVersionResult toEffectiveResult(PolicyVersion v, String kind) {
        return EffectivePolicyVersionResult.builder()
                .policyId(v.getPolicyId())
                .versionId(v.getId())
                .versionNo(v.getVersionNo())
                .versionKind(kind)
                .effectiveFrom(v.getEffectiveFrom())
                .effectiveTo(v.getEffectiveTo())
                .contentHash(v.getContentHash())
                .revision(v.getRevision())
                .parameterSchemaVersion(v.getParameterSchemaVersion())
                .formulaCode(v.getFormulaCode())
                .formulaVersion(v.getFormulaVersion())
                .build();
    }

    private PolicyVersionResponse toVersionResponse(PolicyVersion v) {
        String kind = (v.getEffectiveTo() == null) ? "BASELINE" : "TEMPORARY";
        return PolicyVersionResponse.builder()
                .versionId(v.getId())
                .policyId(v.getPolicyId())
                .versionNo(v.getVersionNo())
                .revision(v.getRevision())
                .status(v.getStatus().name())
                .versionKind(kind)
                .effectiveFrom(v.getEffectiveFrom())
                .effectiveTo(v.getEffectiveTo())
                .contentHash(v.getContentHash())
                .parameterSchemaVersion(v.getParameterSchemaVersion())
                .formulaCode(v.getFormulaCode())
                .formulaVersion(v.getFormulaVersion())
                .createdAt(v.getCreatedAt())
                .submittedAt(v.getSubmittedAt())
                .approvedAt(v.getApprovedAt())
                .publishedAt(v.getPublishedAt())
                .sourceReference(v.getSourceReference())
                .build();
    }

    private void verifyActorOwnership(PolicyDefinition definition) {
        CurrentActorContext actor = actorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        if (definition.getOwnerScope() == PolicyOwnerScope.SYSTEM) {
            if (!RoleScope.SYSTEM.name().equalsIgnoreCase(actor.membershipScope())) {
                throw new BusinessException("Chỉ người dùng phạm vi SYSTEM mới có quyền truy cập chính sách hệ thống",
                        HttpStatus.FORBIDDEN);
            }
        } else if (definition.getOwnerScope() == PolicyOwnerScope.MERCHANT) {
            if (definition.getOwnerId() == null || !definition.getOwnerId().toString().equals(actor.merchantId())) {
                throw new BusinessException("Không có quyền truy cập chính sách của Merchant khác",
                        HttpStatus.FORBIDDEN);
            }
        }
    }
}
