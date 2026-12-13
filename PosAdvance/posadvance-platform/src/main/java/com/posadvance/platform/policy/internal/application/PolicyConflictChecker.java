package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.policy.api.dto.ParameterDraftInput;
import com.posadvance.platform.policy.api.dto.PolicyConflictCheckRequest;
import com.posadvance.platform.policy.api.dto.PolicyConflictResponse;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyDefinitionRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import java.util.function.Function;

/**
 * Service kiểm tra các xung đột chính sách (Policy Conflict Checker - PM-13).
 * - Kiểm tra mâu thuẫn quan hệ giữa các tham số (min > max, thresholdQuantity khi mode=ABOVE_THRESHOLD).
 * - Kiểm tra xung đột thứ bậc phạm vi (Scope Hierarchy): Merchant làm suy yếu ràng buộc bắt buộc của System (STRICTER_ONLY, NON_OVERRIDABLE, MIN_CAP, MAX_FLOOR, FALSE_WINS).
 * - Kiểm tra trùng lặp khoảng thời gian hiệu lực giữa các phiên bản PUBLISHED.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PolicyConflictChecker {

    private final PolicyDefinitionRepository definitionRepository;
    private final PolicyVersionRepository versionRepository;
    private final PolicyVersionParameterRepository parameterRepository;
    private final PolicyRuleRegistry ruleRegistry;

    public PolicyConflictResponse check(PolicyConflictCheckRequest request) {
        if (request == null || request.getRuleTypeCode() == null || request.getRuleTypeCode().isBlank()) {
            return PolicyConflictResponse.builder()
                    .hasConflict(true)
                    .conflicts(List.of("Dữ liệu yêu cầu kiểm tra xung đột không hợp lệ: thiếu ruleTypeCode"))
                    .warnings(List.of())
                    .build();
        }

        List<String> conflicts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (!ruleRegistry.isRegistered(request.getRuleTypeCode())) {
            conflicts.add("Loại quy tắc không tồn tại trong hệ thống: " + request.getRuleTypeCode());
            return PolicyConflictResponse.builder()
                    .hasConflict(true)
                    .conflicts(conflicts)
                    .warnings(warnings)
                    .build();
        }

        PolicyRuleRegistry.RuleDescriptor rule = ruleRegistry.require(request.getRuleTypeCode());

        Map<String, ParameterDraftInput> reqParamMap = (request.getParameters() == null ? List.<ParameterDraftInput>of() : request.getParameters())
                .stream()
                .filter(p -> p != null && p.getParameterKey() != null)
                .collect(Collectors.toMap(ParameterDraftInput::getParameterKey, p -> p, (p1, p2) -> p1, LinkedHashMap::new));

        // 1. Kiểm tra quan hệ nội tại giữa các tham số (Parameter Relation Invariant)
        checkInternalParameterRelations(request.getRuleTypeCode(), reqParamMap, conflicts);

        // 2. Kiểm tra xung đột thứ bậc phạm vi: Merchant/Store làm suy yếu System Policy
        if (request.getOwnerScope() == PolicyOwnerScope.MERCHANT || request.getOwnerScope() == PolicyOwnerScope.STORE) {
            checkHierarchyWeakening(request, rule, reqParamMap, conflicts);
        }

        // 3. Kiểm tra trùng lặp khoảng thời gian hiệu lực với các phiên bản PUBLISHED khác
        if (request.getPolicyId() != null) {
            checkEffectivePeriodOverlap(request, warnings);
        }

        boolean hasConflict = !conflicts.isEmpty();
        return PolicyConflictResponse.builder()
                .hasConflict(hasConflict)
                .conflicts(conflicts)
                .warnings(warnings)
                .build();
    }

    private void checkInternalParameterRelations(
            String ruleTypeCode,
            Map<String, ParameterDraftInput> params,
            List<String> conflicts) {

        if ("PROMOTION_DISCOUNT_PERCENT_RANGE".equals(ruleTypeCode)) {
            ParameterDraftInput minP = params.get("minPercent");
            ParameterDraftInput maxP = params.get("maxPercent");
            if (minP != null && maxP != null && minP.getValueDecimal() != null && maxP.getValueDecimal() != null) {
                if (minP.getValueDecimal().compareTo(maxP.getValueDecimal()) > 0) {
                    conflicts.add("Xung đột giá trị tham số: Tỷ lệ giảm tối thiểu (minPercent: "
                            + minP.getValueDecimal() + "%) lớn hơn tỷ lệ giảm tối đa (maxPercent: "
                            + maxP.getValueDecimal() + "%).");
                }
            }
        }

        if ("INVENTORY_ADJUSTMENT_APPROVAL_POLICY".equals(ruleTypeCode)) {
            ParameterDraftInput modeP = params.get("mode");
            boolean hasThreshold = params.containsKey("thresholdQuantity")
                    && params.get("thresholdQuantity").getValueDecimal() != null;
            if (modeP != null && modeP.getValueText() != null) {
                if ("ABOVE_THRESHOLD".equals(modeP.getValueText()) && !hasThreshold) {
                    conflicts.add("Xung đột cấu hình: Chế độ duyệt ABOVE_THRESHOLD yêu cầu phải có tham số thresholdQuantity.");
                }
            }
        }
    }

    private void checkHierarchyWeakening(
            PolicyConflictCheckRequest request,
            PolicyRuleRegistry.RuleDescriptor rule,
            Map<String, ParameterDraftInput> reqParamMap,
            List<String> conflicts) {

        List<PolicyDefinition> systemDefs = definitionRepository.findByOwnerScope(PolicyOwnerScope.SYSTEM);

        List<PolicyDefinition> matchingSystemDefs = systemDefs.stream()
                .filter(d -> request.getRuleTypeCode().equals(d.getRuleTypeCode()))
                .toList();

        for (PolicyDefinition sysDef : matchingSystemDefs) {
            List<PolicyVersion> publishedSysVersions = versionRepository.findByPolicyIdAndStatus(
                    sysDef.getId(), PolicyLifecycleStatus.PUBLISHED);

            for (PolicyVersion sysVer : publishedSysVersions) {
                if (!isPeriodOverlapping(request.getEffectiveFrom(), request.getEffectiveTo(),
                        sysVer.getEffectiveFrom(), sysVer.getEffectiveTo())) {
                    continue; // Không trùng thời gian áp dụng thì không xung đột hiệu lực
                }

                List<PolicyVersionParameterEntity> sysParams = sysDef.getMergeStrategy() == PolicyMergeStrategy.NON_OVERRIDABLE
                        ? List.of() : parameterRepository.findByVersionIdOrderByParameterKeyAsc(sysVer.getId());
                checkHierarchyPair(request, rule, reqParamMap, sysDef, sysVer, sysParams, conflicts);
            }
        }
    }

    /** PM-09 adapter: compare already validated LIVE snapshots without repository reads.
     * The caller supplies the actual PM-07-selected System mandatory version, not
     * all published baseline/temporary versions. Existing comparison semantics are reused.
     */
    public PolicyConflictResponse checkResolvedHierarchy(PolicyDefinition child, List<ParameterDraftInput> childParameters,
            PolicyDefinition system, PolicyVersion systemVersion, List<PolicyVersionParameterEntity> systemParameters) {
        if (system.getOwnerScope() != PolicyOwnerScope.SYSTEM || !system.isMandatory()
                || !child.getRuleTypeCode().equals(system.getRuleTypeCode())
                || !system.getId().equals(systemVersion.getPolicyId())) {
            throw new IllegalArgumentException("Invalid resolved hierarchy evidence");
        }
        var request = PolicyConflictCheckRequest.builder().ruleTypeCode(child.getRuleTypeCode())
                .ownerScope(child.getOwnerScope()).ownerId(child.getOwnerId()).parameters(childParameters).build();
        var input = childParameters.stream().collect(Collectors.toMap(ParameterDraftInput::getParameterKey, Function.identity()));
        List<String> violations = new ArrayList<>();
        checkHierarchyPair(request, ruleRegistry.require(child.getRuleTypeCode()), input,
                system, systemVersion, systemParameters, violations);
        return PolicyConflictResponse.builder().hasConflict(!violations.isEmpty()).conflicts(violations).warnings(List.of()).build();
    }

    /** PM-09: a Store-targeted rule may not relax its Merchant-wide STRICTER_ONLY ancestor.
     * Both Definitions remain Merchant-owned; the resolver verifies the actual assignment scopes.
     * Reuses the same typed comparison; no database access and no new merge formula.
     */
    public PolicyConflictResponse checkResolvedMerchantNarrowing(PolicyDefinition child, List<ParameterDraftInput> childParameters,
            PolicyDefinition parent, PolicyVersion parentVersion, List<PolicyVersionParameterEntity> parentParameters) {
        if (child.getOwnerScope() != PolicyOwnerScope.MERCHANT || parent.getOwnerScope() != PolicyOwnerScope.MERCHANT
                || child.getOwnerId() == null || !child.getOwnerId().equals(parent.getOwnerId())
                || !child.getRuleTypeCode().equals(parent.getRuleTypeCode())
                || parent.getMergeStrategy() != PolicyMergeStrategy.STRICTER_ONLY
                || !parent.getId().equals(parentVersion.getPolicyId())) {
            throw new IllegalArgumentException("Invalid resolved Merchant hierarchy evidence");
        }
        var request = PolicyConflictCheckRequest.builder().ruleTypeCode(child.getRuleTypeCode())
                .ownerScope(child.getOwnerScope()).ownerId(child.getOwnerId()).parameters(childParameters).build();
        var input = childParameters.stream().collect(Collectors.toMap(ParameterDraftInput::getParameterKey, Function.identity()));
        List<String> violations = new ArrayList<>();
        checkHierarchyPair(request, ruleRegistry.require(child.getRuleTypeCode()), input,
                parent, parentVersion, parentParameters, violations);
        return PolicyConflictResponse.builder().hasConflict(!violations.isEmpty())
                .conflicts(violations.isEmpty() ? List.of() : List.of("Store policy weakens Merchant STRICTER_ONLY constraint"))
                .warnings(List.of()).build();
    }

    private void checkHierarchyPair(PolicyConflictCheckRequest request, PolicyRuleRegistry.RuleDescriptor rule,
            Map<String, ParameterDraftInput> reqParamMap, PolicyDefinition sysDef, PolicyVersion sysVer,
            List<PolicyVersionParameterEntity> sysParams, List<String> conflicts) {
        // Nếu System Policy là NON_OVERRIDABLE
        if (sysDef.getMergeStrategy() == PolicyMergeStrategy.NON_OVERRIDABLE) {
            conflicts.add("Quy tắc Hệ thống mang chiến lược NON_OVERRIDABLE cho " + request.getRuleTypeCode()
                    + " (Chính sách: " + sysDef.getPolicyCode() + ", phiên bản PUBLISHED số " + sysVer.getVersionNo()
                    + "). Phạm vi " + request.getOwnerScope() + " không được phép ghi đè.");
            return;
        }

        // Đọc tham số của phiên bản Hệ thống
        Map<String, PolicyVersionParameterEntity> sysParamMap = sysParams.stream()
                .collect(Collectors.toMap(PolicyVersionParameterEntity::getParameterKey, p -> p, (p1, p2) -> p1));

        String semantics = rule.resolutionSemantics();

        // Kiểm tra MIN_CAP: Cấp dưới không được nới lỏng mức trần (giá trị không được lớn hơn mức trần của System)
        if ("MIN_CAP".equals(semantics)) {
            List<String> capKeys = List.of("maxPercent", "maxAmount", "maxQuantity",
                    "toleranceAmount", "thresholdPercent", "thresholdAmount");

            for (String capKey : capKeys) {
                if (sysParamMap.containsKey(capKey) && reqParamMap.containsKey(capKey)) {
                    BigDecimal sysVal = sysParamMap.get(capKey).getValueDecimal();
                    BigDecimal reqVal = reqParamMap.get(capKey).getValueDecimal();
                    if (sysVal != null && reqVal != null && reqVal.compareTo(sysVal) > 0) {
                        conflicts.add("Chính sách của " + request.getOwnerScope()
                                + " làm suy yếu ràng buộc trần (MIN_CAP) của Hệ thống: tham số '"
                                + capKey + "' (" + reqVal + ") vượt quá giới hạn trần Hệ thống cho phép ("
                                + sysVal + ") tại phiên bản " + sysVer.getVersionNo() + ".");
                    }
                }
            }
        }
        // Kiểm tra MAX_FLOOR: Cấp dưới không được giảm xuống dưới sàn của System (giá trị không được nhỏ hơn sàn)
        else if ("MAX_FLOOR".equals(semantics)) {
            String floorKey = "minMarginPercent";
            if (sysParamMap.containsKey(floorKey) && reqParamMap.containsKey(floorKey)) {
                BigDecimal sysVal = sysParamMap.get(floorKey).getValueDecimal();
                BigDecimal reqVal = reqParamMap.get(floorKey).getValueDecimal();
                if (sysVal != null && reqVal != null && reqVal.compareTo(sysVal) < 0) {
                    conflicts.add("Chính sách của " + request.getOwnerScope()
                            + " làm suy yếu ràng buộc sàn (MAX_FLOOR) của Hệ thống: tham số '"
                            + floorKey + "' (" + reqVal + "%) thấp hơn mức sàn tối thiểu Hệ thống quy định ("
                            + sysVal + "%) tại phiên bản " + sysVer.getVersionNo() + ".");
                }
            }
        }
        // Kiểm tra FALSE_WINS: Nếu System cấm (allowed = false), cấp dưới không được bật (allowed = true)
        else if ("FALSE_WINS".equals(semantics)) {
            String boolKey = "allowed";
            if (sysParamMap.containsKey(boolKey) && reqParamMap.containsKey(boolKey)) {
                Boolean sysVal = sysParamMap.get(boolKey).getValueBoolean();
                Boolean reqVal = reqParamMap.get(boolKey).getValueBoolean();
                if (Boolean.FALSE.equals(sysVal) && Boolean.TRUE.equals(reqVal)) {
                    conflicts.add("Hệ thống quy định không cho phép tùy chọn này (FALSE_WINS) tại phiên bản "
                            + sysVer.getVersionNo() + ". Phạm vi " + request.getOwnerScope()
                            + " không thể kích hoạt cho phép.");
                }
            }
        }
    }

    private void checkEffectivePeriodOverlap(PolicyConflictCheckRequest request, List<String> warnings) {
        List<PolicyVersion> publishedList = versionRepository.findByPolicyIdAndStatus(
                request.getPolicyId(), PolicyLifecycleStatus.PUBLISHED);

        for (PolicyVersion v : publishedList) {
            if (request.getVersionId() != null && request.getVersionId().equals(v.getId())) {
                continue; // Bỏ qua chính phiên bản đang kiểm tra
            }

            if (isPeriodOverlapping(request.getEffectiveFrom(), request.getEffectiveTo(),
                    v.getEffectiveFrom(), v.getEffectiveTo())) {
                String fromStr = v.getEffectiveFrom() != null ? v.getEffectiveFrom().toString() : "-∞";
                String toStr = v.getEffectiveTo() != null ? v.getEffectiveTo().toString() : "+∞";
                warnings.add("Khoảng thời gian hiệu lực có thể trùng lặp với phiên bản PUBLISHED số "
                        + v.getVersionNo() + " (Từ " + fromStr + " đến " + toStr + ").");
            }
        }
    }

    /**
     * Kiểm tra hai khoảng thời gian có giao nhau không. Null đại diện cho vô hạn (-∞ hoặc +∞).
     */
    public boolean isPeriodOverlapping(Instant fromA, Instant toA, Instant fromB, Instant toB) {
        boolean aStartsBeforeBEnds = (toB == null || fromA == null || fromA.isBefore(toB));
        boolean bStartsBeforeAEnds = (toA == null || fromB == null || fromB.isBefore(toA));
        return aStartsBeforeBEnds && bStartsBeforeAEnds;
    }
}
