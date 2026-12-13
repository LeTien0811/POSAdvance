package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.UuidUtils;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyDefinitionRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import com.posadvance.platform.policy.internal.registry.PolicyParameterAssembler;
import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Service xử lý các Use Case của PM-02:
 * 1. updateDraft: Chỉnh sửa trực tiếp PolicyVersion ở trạng thái DRAFT.
 * 2. createDraftFromVersion: Tạo PolicyVersion mới dạng DRAFT từ version đã
 * PUBLISHED.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings("null")
public class PolicyRevisionService {

    private final PolicyDefinitionRepository definitionRepository;
    private final PolicyVersionRepository versionRepository;
    private final PolicyVersionParameterRepository parameterRepository;
    private final PolicyRuleRegistry ruleRegistry;
    private final PolicyParameterAssembler assembler;
    private final PolicyAuditWriter auditWriter;
    private final PolicySnapshotHasher auditHasher;
    private final EntityManager entityManager;

    /**
     * Use Case 1: Chỉnh sửa trực tiếp PolicyVersion ở trạng thái DRAFT.
     * Áp dụng Optimistic Locking qua expectedRevision để tránh Lost Update.
     */
    @Transactional
    public UpdateVersionDraftResponse updateDraft(UUID policyId, UUID versionId,
            UpdateVersionDraftRequest request,
            CurrentActorContext actor) {
        if (policyId == null || versionId == null || request == null) {
            throw new BusinessException("Dữ liệu đầu vào không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Kiểm tra PolicyDefinition và phân quyền sở hữu
        PolicyDefinition definition = definitionRepository.findById(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra PolicyVersion
        PolicyVersion version = versionRepository.findById(versionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyVersion với ID: " + versionId,
                        HttpStatus.NOT_FOUND));

        if (!policyId.equals(version.getPolicyId())) {
            throw new BusinessException("Version " + versionId + " không thuộc về Policy " + policyId,
                    HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ được phép sửa version ở trạng thái DRAFT
        if (version.getStatus() != PolicyLifecycleStatus.DRAFT) {
            throw new BusinessException(
                    "Chỉ được phép chỉnh sửa Version ở trạng thái DRAFT. Trạng thái hiện tại: " + version.getStatus(),
                    HttpStatus.CONFLICT);
        }

        // 4. Kiểm tra expectedRevision chống Lost Update
        if (request.getExpectedRevision() == null || version.getRevision() != request.getExpectedRevision()) {
            throw new BusinessException("Xung đột phiên bản dữ liệu (Revision mismatch: expected "
                    + request.getExpectedRevision() + ", actual " + version.getRevision()
                    + "). Dữ liệu có thể đã bị sửa đổi bởi người dùng khác.", HttpStatus.CONFLICT);
        }

        // 5. Validate toàn bộ Parameters qua RuleType Registry
        PolicyRuleRegistry.RuleDescriptor rule = ruleRegistry.require(definition.getRuleTypeCode());
        List<PolicyParameterInput> inputs = (request.getParameters() == null ? List.<ParameterDraftInput>of()
                : request.getParameters())
                .stream()
                .filter(Objects::nonNull)
                .map(ParameterDraftInput::toRegistryInput)
                .toList();

        List<PolicyParameterInput> validatedInputs;
        try {
            validatedInputs = ruleRegistry.validate(definition.getRuleTypeCode(), version.getParameterSchemaVersion(),
                    inputs);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(
                    "Lỗi tham số quy tắc (" + definition.getRuleTypeCode() + "): " + ex.getMessage(),
                    HttpStatus.BAD_REQUEST);
        }

        // 6. Load danh sách Parameters hiện có
        List<PolicyVersionParameterEntity> existingParams = parameterRepository
                .findByVersionIdOrderByParameterKeyAsc(versionId);
        String auditBeforeHash = auditHasher.sha256(definition, version, existingParams);
        Map<String, PolicyVersionParameterEntity> existingByKey = existingParams.stream()
                .collect(Collectors.toMap(p -> p.getParameterKey(), p -> p, (p1, p2) -> p1, LinkedHashMap::new));

        Map<String, PolicyParameterInput> newByKey = validatedInputs.stream()
                .collect(Collectors.toMap(p -> p.key(), p -> p, (p1, p2) -> p1, LinkedHashMap::new));

        Set<String> changedKeys = new LinkedHashSet<>();
        List<PolicyVersionParameterEntity> toSave = new ArrayList<>();
        List<PolicyVersionParameterEntity> toDelete = new ArrayList<>();

        Map<String, Object> beforeData = new LinkedHashMap<>();
        Map<String, Object> afterData = new LinkedHashMap<>();

        // 7. Cập nhật tham số đã có hoặc thêm tham số mới
        for (Map.Entry<String, PolicyParameterInput> entry : newByKey.entrySet()) {
            String key = entry.getKey();
            PolicyParameterInput newInput = entry.getValue();

            if (existingByKey.containsKey(key)) {
                PolicyVersionParameterEntity existing = existingByKey.get(key);
                if (isValueChanged(existing, newInput)) {
                    beforeData.put(key, snapshotParameter(existing));

                    existing.setValueDecimal(newInput.decimalValue());
                    existing.setValueBoolean(newInput.booleanValue());
                    existing.setValueText(newInput.textValue());
                    existing.setValueUnit(newInput.unit());

                    toSave.add(existing);
                    changedKeys.add(key);
                    afterData.put(key, snapshotParameter(existing));
                }
            } else {
                // Thêm parameter mới với UUID PK mới
                PolicyVersionParameterEntity newRow = new PolicyVersionParameterEntity();
                newRow.setId(UUID.randomUUID());
                newRow.setVersionId(versionId);
                newRow.setParameterKey(key);
                newRow.setValueDecimal(newInput.decimalValue());
                newRow.setValueBoolean(newInput.booleanValue());
                newRow.setValueText(newInput.textValue());
                newRow.setValueUnit(newInput.unit());

                toSave.add(newRow);
                changedKeys.add(key);
                afterData.put(key, snapshotParameter(newRow));
            }
        }

        // 8. Kiểm tra các tham số bị xóa khỏi request
        for (Map.Entry<String, PolicyVersionParameterEntity> entry : existingByKey.entrySet()) {
            String key = entry.getKey();
            if (!newByKey.containsKey(key)) {
                PolicyRuleRegistry.ParameterSpec spec = rule.parameters().get(key);
                if (spec != null && spec.required()) {
                    throw new BusinessException("Không được phép xóa tham số bắt buộc: " + key, HttpStatus.BAD_REQUEST);
                }
                PolicyVersionParameterEntity removed = entry.getValue();
                beforeData.put(key, snapshotParameter(removed));
                toDelete.add(removed);
                changedKeys.add(key);
            }
        }

        if (!toDelete.isEmpty()) {
            parameterRepository.deleteAll(toDelete);
        }
        if (!toSave.isEmpty()) {
            parameterRepository.saveAll(toSave);
        }

        // 9. Cập nhật metadata và kích hoạt Optimistic Locking trên PolicyVersion
        if (request.getReason() != null && !request.getReason().isBlank()) {
            version.setSourceReference(request.getReason().trim());
        }
        // Force optimistic lock increment trên PolicyVersion để revision chắc chắn tăng
        // khi commit
        entityManager.lock(version, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        entityManager.flush();

        version.setUpdatedBy(UuidUtils.parseActorUuid(actor));

        // 10. Ghi Audit Event
        beforeData.put("contentHash", auditBeforeHash);
        auditWriter.record(
                policyId,
                versionId,
                UuidUtils.parseActorUuid(actor),
                "POLICY_DRAFT_UPDATED",
                request.getReason() != null ? request.getReason() : "Cập nhật bản nháp tham số",
                beforeData,
                afterData);

        // 11. Trả response phản ánh dữ liệu mới nhất
        List<PolicyVersionParameterEntity> updatedParams = parameterRepository
                .findByVersionIdOrderByParameterKeyAsc(versionId);
        List<ParameterListResponse> paramResponses = updatedParams.stream()
                .map(this::toParameterResponse)
                .toList();

        return UpdateVersionDraftResponse.builder()
                .policyId(policyId)
                .versionId(version.getId())
                .versionNo(version.getVersionNo())
                .revision(version.getRevision())
                .status(version.getStatus().name())
                .basedOnSourceVersionId(version.getBasedOnSourceVersionId())
                .parameterSchemaVersion(version.getParameterSchemaVersion())
                .parameters(paramResponses)
                .changedParameterKeys(changedKeys)
                .build();
    }

    /**
     * Use Case 2: Tạo Version DRAFT mới từ một Version đã PUBLISHED.
     * Sử dụng Locking trên PolicyDefinition để kiểm soát concurrency cấp versionNo
     * an toàn.
     */
    @Transactional
    public CreateDraftFromVersionResponse createDraftFromVersion(UUID policyId,
            CreateDraftFromVersionRequest request,
            CurrentActorContext actor) {
        if (policyId == null || request == null || request.getSourceVersionId() == null) {
            throw new BusinessException("Dữ liệu yêu cầu không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // 1. Lock PolicyDefinition để tránh race condition khi cấp versionNo
        PolicyDefinition definition = definitionRepository.findByIdWithLock(policyId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy PolicyDefinition với ID: " + policyId,
                        HttpStatus.NOT_FOUND));
        verifyActorOwnership(definition, actor);

        // 2. Kiểm tra Version nguồn
        PolicyVersion sourceVersion = versionRepository.findById(request.getSourceVersionId())
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy Version nguồn với ID: " + request.getSourceVersionId(), HttpStatus.NOT_FOUND));

        if (!policyId.equals(sourceVersion.getPolicyId())) {
            throw new BusinessException(
                    "Version nguồn " + request.getSourceVersionId() + " không thuộc về Policy " + policyId,
                    HttpStatus.BAD_REQUEST);
        }

        // 3. Chỉ chấp nhận Version nguồn đã PUBLISHED
        if (sourceVersion.getStatus() != PolicyLifecycleStatus.PUBLISHED) {
            throw new BusinessException(
                    "Chỉ được phép tạo bản nháp mới từ phiên bản đã PUBLISHED. Trạng thái hiện tại: "
                            + sourceVersion.getStatus(),
                    HttpStatus.CONFLICT);
        }

        // 4. Cấp versionNo mới = MAX(versionNo) + 1
        int currentMaxVersionNo = versionRepository.findByPolicyIdOrderByVersionNoDesc(policyId).stream()
                .mapToInt(v -> v.getVersionNo())
                .max()
                .orElse(0);
        int nextVersionNo = currentMaxVersionNo + 1;

        // 5. Tạo PolicyVersion mới dạng DRAFT
        UUID newVersionId = UUID.randomUUID();
        PolicyVersion newVersion = PolicyVersion.builder()
                .id(newVersionId)
                .policyId(policyId)
                .versionNo(nextVersionNo)
                .basedOnSourceVersionId(sourceVersion.getId())
                .status(PolicyLifecycleStatus.DRAFT)
                .parameterSchemaVersion(sourceVersion.getParameterSchemaVersion())
                .formulaCode(sourceVersion.getFormulaCode())
                .formulaVersion(sourceVersion.getFormulaVersion())
                .effectiveFrom(sourceVersion.getEffectiveFrom())
                .effectiveTo(sourceVersion.getEffectiveTo())
                .sourceReference(request.getReason() != null && !request.getReason().isBlank()
                        ? request.getReason().trim()
                        : "Kế thừa từ version " + sourceVersion.getVersionNo())
                .build();

        PolicyVersion savedVersion = versionRepository.save(newVersion);

        // 6. Deep-copy toàn bộ Parameters từ Version nguồn và áp dụng Overrides
        List<PolicyVersionParameterEntity> sourceParams = parameterRepository
                .findByVersionIdOrderByParameterKeyAsc(sourceVersion.getId());
        Map<String, PolicyParameterInput> mergedParams = new LinkedHashMap<>();

        for (PolicyVersionParameterEntity sp : sourceParams) {
            mergedParams.put(sp.getParameterKey(), new PolicyParameterInput(
                    sp.getParameterKey(),
                    sp.getValueDecimal(),
                    sp.getValueBoolean(),
                    sp.getValueText(),
                    sp.getValueUnit()));
        }

        if (request.getParameterOverrides() != null) {
            for (ParameterDraftInput override : request.getParameterOverrides()) {
                if (override != null && override.getParameterKey() != null) {
                    mergedParams.put(override.getParameterKey(), override.toRegistryInput());
                }
            }
        }

        // 7. Validate tập tham số đã merge bằng RuleType Registry
        List<PolicyParameterInput> validatedInputs;
        try {
            validatedInputs = ruleRegistry.validate(
                    definition.getRuleTypeCode(),
                    savedVersion.getParameterSchemaVersion(),
                    new ArrayList<>(mergedParams.values()));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(
                    "Lỗi xác thực tham số sau khi override (" + definition.getRuleTypeCode() + "): " + ex.getMessage(),
                    HttpStatus.BAD_REQUEST);
        }

        // 8. Tạo mới Entity cho từng tham số với UUID PK hoàn toàn mới thông qua
        // assembler
        List<PolicyVersionParameterEntity> newParamRows = assembler.createRows(savedVersion.getId(), validatedInputs);
        List<PolicyVersionParameterEntity> savedParams = parameterRepository.saveAll(newParamRows);

        // 9. Ghi Audit Event
        auditWriter.record(
                policyId,
                savedVersion.getId(),
                UuidUtils.parseActorUuid(actor),
                "POLICY_VERSION_DRAFT_CREATED",
                request.getReason() != null ? request.getReason()
                        : "Tạo bản nháp mới từ version " + sourceVersion.getVersionNo());

        // 10. Trả response
        List<ParameterListResponse> paramResponses = savedParams.stream()
                .map(this::toParameterResponse)
                .toList();

        return CreateDraftFromVersionResponse.builder()
                .policyId(policyId)
                .versionId(savedVersion.getId())
                .versionNo(savedVersion.getVersionNo())
                .revision(savedVersion.getRevision())
                .status(savedVersion.getStatus().name())
                .basedOnSourceVersionId(savedVersion.getBasedOnSourceVersionId())
                .parameterSchemaVersion(savedVersion.getParameterSchemaVersion())
                .parameters(paramResponses)
                .sourceVersionNo(sourceVersion.getVersionNo())
                .build();
    }

    private void verifyActorOwnership(PolicyDefinition definition, CurrentActorContext actor) {
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }
        PolicyOwnerScope ownerScope = definition.getOwnerScope();
        if (ownerScope == null) {
            throw new BusinessException("PolicyDefinition thiếu ownerScope", HttpStatus.INTERNAL_SERVER_ERROR);
        }

        String actorScope = actor.membershipScope();
        if (ownerScope == PolicyOwnerScope.SYSTEM) {
            if (actorScope == null || !PolicyOwnerScope.SYSTEM.name().equalsIgnoreCase(actorScope)) {
                throw new BusinessException("Chỉ người dùng có quyền SYSTEM mới được thao tác trên Policy hệ thống",
                        HttpStatus.FORBIDDEN);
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
                throw new BusinessException("merchantId của Actor không đúng định dạng UUID: " + actorMerchantId,
                        HttpStatus.FORBIDDEN);
            }
            if (!definitionOwnerId.equals(parsedActorMerchantId)) {
                throw new BusinessException("Bạn không có quyền thao tác trên chính sách của Merchant khác",
                        HttpStatus.FORBIDDEN);
            }
        } else {
            throw new BusinessException("Phạm vi sở hữu không được hỗ trợ: " + ownerScope, HttpStatus.FORBIDDEN);
        }
    }

    private boolean isValueChanged(PolicyVersionParameterEntity existing, PolicyParameterInput newInput) {
        boolean decimalChanged;
        if (existing.getValueDecimal() == null && newInput.decimalValue() == null) {
            decimalChanged = false;
        } else if (existing.getValueDecimal() != null && newInput.decimalValue() != null) {
            decimalChanged = existing.getValueDecimal().compareTo(newInput.decimalValue()) != 0;
        } else {
            decimalChanged = true;
        }

        boolean booleanChanged = !Objects.equals(existing.getValueBoolean(), newInput.booleanValue());
        boolean textChanged = !Objects.equals(existing.getValueText(), newInput.textValue());
        boolean unitChanged = !Objects.equals(existing.getValueUnit(), newInput.unit());

        return decimalChanged || booleanChanged || textChanged || unitChanged;
    }

    private Map<String, Object> snapshotParameter(PolicyVersionParameterEntity p) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", p.getParameterKey());
        map.put("decimal", p.getValueDecimal());
        map.put("boolean", p.getValueBoolean());
        map.put("text", p.getValueText());
        map.put("unit", p.getValueUnit());
        return map;
    }

    private ParameterListResponse toParameterResponse(PolicyVersionParameterEntity param) {
        return ParameterListResponse.builder()
                .versionParameterId(param.getId())
                .parameterKey(param.getParameterKey())
                .valueDecimal(param.getValueDecimal())
                .valueBoolean(param.getValueBoolean())
                .valueText(param.getValueText())
                .valueUnit(param.getValueUnit())
                .build();
    }
}
