package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MER-04 — vòng đời Merchant ACTIVE/SUSPENDED theo DEC-04/05.
 *
 * <p>Provenance đình chỉ được ghi bền vững vào outbox cùng transaction
 * (source/actor/reason/time); chỉ nguồn đã đình chỉ mới khôi phục được,
 * provenance không rõ thì từ chối, không đoán. Merchant SUSPENDED bị chặn ở
 * tầng nhánh (OrganizationBranchApi/WorkspaceAccess) nên Store/Member con
 * không vận hành được, nhưng trạng thái riêng của Store không bị sửa và
 * không tự khôi phục khi Merchant mở lại.</p>
 */
@Service
@RequiredArgsConstructor
public class MerchantStatusService {
    public record StatusView(String merchantId, String status, String suspensionSource) {}

    public record ManagedMerchant(String merchantId, String displayName, String taxCode,
            MerchantStatus status, boolean canManageStatus) {}

    private static final String MANAGEMENT = "MERCHANT_MANAGEMENT";
    private static final String DIRECTORY = "MERCHANT_DIRECTORY";
    private final MerchantRepository merchants;
    private final MerchantGroupAssignmentRepository groupBindings;
    private final MerchantQueryApi merchantQuery;
    private final GroupQueryApi groups;
    private final AuthorizationApi authorization;
    private final WorkspaceAccessApi access;
    private final MerchantOutboxApi outbox;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    /** Nguồn đình chỉ suy từ scope đã xác minh của actor, không tin client khai. */
    static String actorSource(CurrentActorContext actor) {
        if (actor == null) return null;
        if ("GROUP".equals(actor.membershipScope())) return "GROUP";
        if (actor.assignmentOwner()) return "MERCHANT_OWNER";
        return null;
    }

    /** Chỉ đúng nguồn đã đình chỉ mới khôi phục; provenance lạ/thiếu đều từ chối. */
    static boolean canReactivate(String suspensionSource, String actorSource) {
        return suspensionSource != null && suspensionSource.equals(actorSource);
    }

    @Transactional(readOnly = true)
    public List<ManagedMerchant> listManaged(CurrentActorContext actor) {
        if (!groupContext(actor) || groups.findById(actor.groupId())
                .filter(group -> "ACTIVE".equals(group.status())).isEmpty()) {
            throw denied();
        }
        String subject = authenticatedSubject(actor);
        boolean canManage = allows(actor, authorization.author(MANAGEMENT, "GROUP", actor.groupId(), null, subject));
        if (!canManage && !allows(actor, authorization.author(DIRECTORY, "GROUP", actor.groupId(), null, subject))) {
            throw denied();
        }
        var ids = groupBindings.findLifecycleMerchantIds(actor.groupId(), null);
        var rows = merchantQuery.findByIds(ids);
        return ids.stream().map(rows::get).filter(Objects::nonNull)
                .filter(merchant -> merchant.status() != null)
                .map(merchant -> new ManagedMerchant(merchant.merchantId(), merchant.displayName(), merchant.taxCode(),
                        merchant.status(), canManage && (merchant.isActive()
                                || canReactivate(latestSuspensionSource(merchant.merchantId()), "GROUP"))))
                .toList();
    }

    private static boolean groupContext(CurrentActorContext actor) {
        return actor != null && "GROUP".equals(actor.membershipScope())
                && actor.membershipDomain() == MembershipDomain.GROUP
                && actor.groupId() != null && !actor.groupId().isBlank()
                && actor.merchantId() == null && actor.storeId() == null && actor.membershipId() != null;
    }

    private static String authenticatedSubject(CurrentActorContext actor) {
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        if (subject == null || !subject.equals(actor.subject())) throw denied();
        return subject;
    }

    private static boolean allows(CurrentActorContext actor, AuthorizationDecisionDto decision) {
        return decision != null && decision.isAllowed()
                && Objects.equals(actor.membershipId(), decision.membershipId())
                && Objects.equals(actor.merchantId(), decision.merchantId());
    }

    @Transactional
    public StatusView change(CurrentActorContext actor, String merchantId, MerchantStatus next, String reason) {
        if (merchantId == null || merchantId.isBlank() || next == null
                || reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessException("MERCHANT_STATUS_CONFLICT", HttpStatus.CONFLICT);
        }
        String source = actorSource(actor);
        if (source == null || actor.membershipId() == null) throw denied();
        String subject = authenticatedSubject(actor);
        if ("GROUP".equals(source)) {
            // Only this lifecycle operation may target a suspended child. Normal workspace
            // fences deliberately reject suspended branches and remain unchanged.
            if (!groupContext(actor)
                    || !allows(actor, authorization.author(MANAGEMENT, "GROUP", actor.groupId(), null, subject))
                    || groupBindings.findLifecycleMerchantIds(actor.groupId(), merchantId).isEmpty()) {
                throw denied();
            }
        } else {
            if (!allows(actor, authorization.author(MANAGEMENT, "MERCHANT", merchantId, actor.storeId(), subject))) {
                throw denied();
            }
            access.lockWrite(MANAGEMENT, merchantId, actor.membershipId(), actor.storeId());
        }
        var merchant = merchants.lockForAuthorization(merchantId).orElseThrow(MerchantStatusService::denied);
        if ("GROUP".equals(source)) {
            // Merchant before Group, same order as owner upgrade. Re-check binding
            // only after the normal locked Group role and permission decision.
            if (!allows(actor, authorization.lockAndAuthorize(MANAGEMENT, null, subject))
                    || groupBindings.findLifecycleMerchantIds(actor.groupId(), merchantId).isEmpty()) {
                throw denied();
            }
        }
        String previous = merchant.getStatus();
        if (next.name().equals(previous)) {
            return new StatusView(merchantId, previous, latestSuspensionSource(merchantId));
        }
        if (MerchantStatus.ACTIVE.name().equals(previous) && next == MerchantStatus.SUSPENDED) {
            merchant.setStatus(next.name());
            merchants.flush();
            appendEvent(merchantId, "MERCHANT_SUSPENDED", source, actor.membershipId(), reason);
            return new StatusView(merchantId, next.name(), source);
        }
        if (MerchantStatus.SUSPENDED.name().equals(previous) && next == MerchantStatus.ACTIVE) {
            String suspensionSource = latestSuspensionSource(merchantId);
            if (!canReactivate(suspensionSource, source)) throw denied();
            merchant.setStatus(next.name());
            merchants.flush();
            appendEvent(merchantId, "MERCHANT_REACTIVATED", source, actor.membershipId(), reason);
            return new StatusView(merchantId, next.name(), null);
        }
        throw new BusinessException("MERCHANT_STATUS_CONFLICT", HttpStatus.CONFLICT);
    }

    /** Provenance mới nhất từ outbox; không có bản ghi thì null và khôi phục bị từ chối. */
    private String latestSuspensionSource(String merchantId) {
        var rows = jdbc.queryForList("""
                SELECT CASE WHEN event_type = 'MERCHANT_SUSPENDED' THEN payload END
                FROM merchants_schema.merchant_outbox_events
                WHERE aggregate_type = 'MERCHANT' AND aggregate_id = ?
                  AND event_type IN ('MERCHANT_SUSPENDED', 'MERCHANT_REACTIVATED')
                ORDER BY occurred_at DESC, created_at DESC LIMIT 1
                """, String.class, merchantId);
        if (rows.isEmpty() || rows.getFirst() == null) return null;
        try {
            var payload = objectMapper.readTree(rows.getFirst());
            if (payload == null || !"MERCHANT_SUSPENDED".equals(payload.path("eventType").asText())) return null;
            String source = payload.path("source").asText();
            return ("GROUP".equals(source) || "MERCHANT_OWNER".equals(source)) ? source : null;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private void appendEvent(String merchantId, String eventType, String source, String actorId, String reason) {
        outbox.append(new CreateOutboxEventCommand(
                UUID.randomUUID().toString(), eventType, 1, 1, "merchant", "MERCHANT", merchantId, null,
                "merchant.lifecycle", merchantId, LocalDateTime.now(), null,
                Map.of("eventType", eventType, "source", source, "actorMembershipId", actorId, "reason", reason)));
    }

    private static BusinessException denied() {
        return new BusinessException("MERCHANT_STATUS_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
