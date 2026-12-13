package com.posadvance.platform.notification.internal;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.notification.api.MailPermissions;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class NotificationDeliveryManagement {
    private final NotificationDeliveryRepository deliveries;
    private final NotificationDeliveryAuditRepository audits;
    private final NotificationDeliveries worker;
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi workspace;
    private final AuthorizationApi authorization;
    private final jakarta.persistence.EntityManager entityManager;

    private static BusinessException denied() {
        return new BusinessException("MAIL_DELIVERY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private NotificationDelivery owned(String id, boolean lock) {
        var delivery = deliveries.findById(id).orElseThrow(NotificationDeliveryManagement::denied);
        var actor = actors.current();
        if (actor == null || actor.membershipId() == null || actor.subject() == null) throw denied();
        if (delivery.getGroupId() != null) {
            if (!"GROUP".equals(actor.membershipScope()) || !delivery.getGroupId().equals(actor.groupId())) throw denied();
            var decision = lock ? authorization.lockAndAuthorize(MailPermissions.DELIVERY, actor.storeId(), actor.subject())
                    : authorization.author(MailPermissions.DELIVERY, "MAIL_DELIVERY", id, actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())
                    || !Objects.equals(actor.merchantId(), decision.merchantId())) throw denied();
            return lock ? lockDelivery(id) : delivery;
        }
        if (actor.merchantId() == null || !actor.merchantId().equals(delivery.getMerchantId())) throw denied();
        if (delivery.getStoreId() == null) {
            if (actor.nativeStore() || !"MERCHANT".equals(actor.membershipScope())) throw denied();
        } else if (!workspace.canViewStore(actor, delivery.getStoreId())) {
            throw denied();
        }
        var decision = authorization.author(MailPermissions.DELIVERY, "MAIL_DELIVERY", id,
                delivery.getStoreId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) throw denied();
        if (lock) workspace.lockWrite(MailPermissions.DELIVERY, actor.merchantId(), actor.membershipId(), delivery.getStoreId());
        return lock ? lockDelivery(id) : delivery;
    }

    private NotificationDelivery lockDelivery(String id) {
        var delivery = deliveries.lock(id).orElseThrow(NotificationDeliveryManagement::denied);
        entityManager.refresh(delivery, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return delivery;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> status(String id) {
        var delivery = owned(id, false);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("deliveryId", id);
        result.put("status", delivery.getStatus());
        result.put("attempts", delivery.getAttempts());
        result.put("version", delivery.getVersion());
        result.put("withdrawnAt", delivery.getWithdrawnAt());
        result.put("errorCode", delivery.getErrorCode());
        result.put("templateVersionId", delivery.getTemplateVersionId());
        result.put("history", audits.findByDeliveryIdOrderByOccurredAtAsc(id).stream()
                .map(a -> Map.of("action", a.getAction(), "occurredAt", a.getOccurredAt(), "actor", a.getActor())).toList());
        return result;
    }

    @Transactional
    public void retry(String id, long expected) {
        var delivery = owned(id, true);
        if (delivery.getWithdrawnAt() != null || !Objects.equals(delivery.getVersion(), expected)
                || !Set.of("READY", "BLOCKED_SOURCE", "BLOCKED_CONFIGURATION").contains(delivery.getStatus())) {
            throw new BusinessException("DELIVERY_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
        }
        delivery.setStatus("READY");
        delivery.setNextAttempt(Instant.now());
        worker.audit(delivery, "RETRY_BEFORE_TRANSPORT", actors.current().subject(), null);
    }

    @Transactional
    public void recordObservation(String id, long expected, String reference) {
        var delivery = owned(id, true);
        if (!Objects.equals(delivery.getVersion(), expected) || !"UNKNOWN".equals(delivery.getStatus())
                || reference == null || !reference.matches("[A-Za-z0-9_.:-]{8,120}")) {
            throw new BusinessException("INVALID_DELIVERY_RECONCILIATION", HttpStatus.CONFLICT);
        }
        // Nhận xét của người vận hành không chứng minh nhà cung cấp đã gửi email.
        worker.audit(delivery, "OPERATOR_OBSERVATION", actors.current().subject(), reference);
    }
}
