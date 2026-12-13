package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import java.time.LocalDateTime;
import java.util.Map;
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

    private final MerchantRepository merchants;
    private final WorkspaceAccessApi access;
    private final MerchantOutboxApi outbox;
    private final JdbcTemplate jdbc;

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

    @Transactional
    public StatusView change(CurrentActorContext actor, String merchantId, MerchantStatus next, String reason) {
        if (merchantId == null || merchantId.isBlank() || next == null
                || reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessException("MERCHANT_STATUS_CONFLICT", HttpStatus.CONFLICT);
        }
        String source = actorSource(actor);
        if (source == null || actor.membershipId() == null) throw denied();
        // Khóa ghi theo permission + nhánh; actor Group phải thuộc đúng Group của Merchant.
        access.lockWrite("MERCHANT_MANAGEMENT", merchantId, actor.membershipId(), actor.storeId());
        var merchant = merchants.lockForAuthorization(merchantId).orElseThrow(MerchantStatusService::denied);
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
                SELECT payload FROM merchants_schema.merchant_outbox_events
                WHERE aggregate_type = 'MERCHANT' AND aggregate_id = ?
                  AND event_type IN ('MERCHANT_SUSPENDED', 'MERCHANT_REACTIVATED')
                ORDER BY occurred_at DESC, created_at DESC LIMIT 1
                """, String.class, merchantId);
        if (rows.isEmpty() || rows.getFirst() == null) return null;
        String payload = rows.getFirst();
        if (payload.contains("\"eventType\":\"MERCHANT_REACTIVATED\"")) return null;
        if (payload.contains("\"source\":\"GROUP\"")) return "GROUP";
        if (payload.contains("\"source\":\"MERCHANT_OWNER\"")) return "MERCHANT_OWNER";
        return null;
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
