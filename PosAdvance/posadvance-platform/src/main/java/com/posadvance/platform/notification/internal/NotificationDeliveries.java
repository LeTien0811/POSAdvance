package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.*;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.MailContracts.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.data.domain.PageRequest;
import java.time.*;
import java.util.*;
@Service @RequiredArgsConstructor
class NotificationDeliveries implements NotificationApi {
    record Prepared(String id,String lease,String recipient,Rendered rendered){@Override public String toString(){return "PreparedMail[redacted]";}}
    private final NotificationDeliveryRepository deliveries;private final MailTemplateApi templates;private final ObjectProvider<NotificationSource> sources;
    private final MailDeliveryTransport transport;
    private final SystemMailLibrary library;
    private final StructuredMailRenderer renderer;
    private final com.posadvance.platform.group.api.GroupQueryApi groups;

    private void requireGroup(SendMailCommand command) {
        if (groups.findById(command.groupId()).filter(group -> "ACTIVE".equals(group.status())).isEmpty()) {
            throw new com.posadvance.platform.common.exception.BusinessException("NOTIFICATION_GROUP_INACTIVE",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
    }
    private final NotificationDeliveryAuditRepository audits;
    private final jakarta.persistence.EntityManager entityManager;
    private NotificationSource adapter(SourceKind kind){var selected=sources.orderedStream().filter(s->s.kind()==kind).toList();if(selected.size()!=1)throw new IllegalStateException("NOTIFICATION_SOURCE_UNAVAILABLE_OR_AMBIGUOUS");return selected.getFirst();}
    @Transactional(propagation=Propagation.MANDATORY) public void requireSafeReissue(SourceKind kind,String sourceId,String revision) {
        if (kind==null || sourceId==null || revision==null) throw new IllegalArgumentException("INVALID_NOTIFICATION_COMMAND");
        for (var delivery:deliveries.lockForSource(kind,sourceId,revision)) {
            entityManager.refresh(delivery, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (Set.of("SENDING","UNKNOWN").contains(delivery.getStatus()))
                throw new com.posadvance.platform.common.exception.BusinessException("DELIVERY_RECONCILIATION_REQUIRED",org.springframework.http.HttpStatus.CONFLICT);
        }
    }
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void withdrawSource(SourceKind kind, String sourceId) {
        withdrawSourceOutcome(kind, sourceId);
    }

    /**
     * DEC-01: hủy thư đang xếp hàng ngay trong transaction của nguồn; thư đã gửi
     * chỉ recall khi transport hỗ trợ (worker thực hiện ngoài transaction và chỉ
     * coi là thành công khi provider xác nhận), ngược lại xếp đúng một thư
     * đính chính idempotent qua commandKey. UNKNOWN giữ để reconcile, chưa gửi
     * correction khi chưa biết thư gốc có tới người nhận hay không.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WithdrawalOutcome withdrawSourceOutcome(SourceKind kind, String sourceId) {
        int queuedCancelled = 0, sentUnrecalled = 0, recallPending = 0, unknown = 0;
        for (var row : deliveries.lockSourceDeliveries(kind, sourceId)) {
            entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (row.getTemplateKey() == TemplateKey.WORKING_RENEWAL_CANCELLED) continue;
            if (row.getWithdrawnAt() != null) {
                if ("SENT".equals(row.getStatus()) && !"RECALLED_CONFIRMED".equals(row.getErrorCode())) sentUnrecalled++;
                if (Set.of("UNKNOWN", "SENDING").contains(row.getStatus())) unknown++;
                continue;
            }
            row.setWithdrawnAt(Instant.now());
            if (Set.of("READY", "BLOCKED_CONFIGURATION", "BLOCKED_SOURCE").contains(row.getStatus())) {
                row.setStatus("CANCELLED");
                row.setErrorCode("SOURCE_WITHDRAWN");
                audit(row, "CANCELLED", "SOURCE", null);
                queuedCancelled++;
            } else if (Set.of("UNKNOWN", "SENDING").contains(row.getStatus())) {
                audit(row, "WITHDRAWAL_REQUIRES_RECONCILIATION", "SOURCE", null);
                unknown++;
            } else if ("SENT".equals(row.getStatus())) {
                if (transport.recallSupported()) {
                    row.setErrorCode("RECALL_PENDING");
                    row.setNextAttempt(Instant.now());
                    audit(row, "RECALL_PENDING", "SOURCE", null);
                    recallPending++;
                } else {
                    audit(row, "WITHDRAWN_AFTER_SEND_NO_RECALL", "SOURCE", null);
                    sentUnrecalled++;
                    enqueueCorrection(row);
                }
            }
        }
        return new WithdrawalOutcome(queuedCancelled, sentUnrecalled, recallPending, unknown);
    }

    /** Xếp thư đính chính do nguồn sở hữu nội dung; commandKey bảo đảm đúng một thư. */
    private void enqueueCorrection(NotificationDelivery original) {
        var command = new SendMailCommand(
                new SourceReference(original.getSourceKind(), original.getSourceId(), original.getSourceRevision()),
                new RecipientReference(original.getRecipientKind(), original.getRecipientId()),
                original.getTemplateKey(), original.getMerchantId(), original.getStoreId(), original.getGroupId());
        try {
            adapter(original.getSourceKind()).correctionCommand(command).ifPresent(this::enqueue);
        } catch (RuntimeException ex) {
            // Lỗi xếp correction không được rollback hủy nguồn/ghi outcome; audit để reconcile.
            audit(original, "CORRECTION_ENQUEUE_FAILED", "SOURCE", null);
        }
    }

    @Transactional(readOnly = true)
    public List<String> dueRecall() {
        return deliveries.findRecallDue(Instant.now(), PageRequest.of(0, 50)).stream()
                .map(NotificationDelivery::getDeliveryId).toList();
    }

    /** Ghi kết quả recall do worker gọi ngoài transaction; chưa xác nhận thì gửi correction. */
    @Transactional
    public void recallOutcome(String id, boolean confirmed) {
        var delivery = deliveries.lock(id).orElseThrow();
        entityManager.refresh(delivery, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!"SENT".equals(delivery.getStatus()) || !"RECALL_PENDING".equals(delivery.getErrorCode())) return;
        if (confirmed) {
            delivery.setErrorCode("RECALLED_CONFIRMED");
            audit(delivery, "RECALLED_CONFIRMED", "WORKER", null);
        } else {
            delivery.setErrorCode("RECALL_NOT_CONFIRMED");
            audit(delivery, "RECALL_NOT_CONFIRMED", "WORKER", null);
            enqueueCorrection(delivery);
        }
    }

    @Transactional(propagation=Propagation.MANDATORY) public String enqueue(SendMailCommand c) {
        if(c==null || c.source()==null || c.recipient()==null || c.source().kind()==null || c.source().id()==null || c.source().revision()==null || c.recipient().kind()==null || c.recipient().id()==null || c.template()==null || (c.merchantId()==null)==(c.groupId()==null) || (c.groupId()!=null && c.storeId()!=null))throw new IllegalArgumentException("INVALID_NOTIFICATION_COMMAND");
        // Source validation precedes pin/persistence, no arbitrary recipient can be supplied.
        if (c.groupId() != null) requireGroup(c);
        adapter(c.source().kind()).resolve(c);
        String key=hash(c.source().kind()+":"+c.source().id()+":"+c.source().revision()+":"+c.recipient().kind()+":"+c.recipient().id()+":"+c.template()+":"+c.merchantId()+":"+c.storeId()+(c.groupId()==null?"":":GROUP:"+c.groupId()));
        var prior=deliveries.findByCommandKey(key);if(prior.isPresent())return prior.get().getDeliveryId();
        var pin=c.groupId()==null?templates.pin(c.template(),c.merchantId(),c.storeId(),"vi"):new Pin(library.id(c.template()),library.config(c.template()).layout(),1);var d=new NotificationDelivery();d.setDeliveryId(UUID.randomUUID().toString());d.setCommandKey(key);d.setSourceKind(c.source().kind());d.setSourceId(c.source().id());d.setSourceRevision(c.source().revision());d.setRecipientKind(c.recipient().kind());d.setRecipientId(c.recipient().id());d.setTemplateKey(c.template());d.setMerchantId(c.merchantId());d.setStoreId(c.storeId());d.setGroupId(c.groupId());d.setTemplateVersionId(pin.versionId());d.setLayout(pin.layout());d.setLayoutVersion(pin.layoutVersion());d.setStatus("READY");d.setCreatedAt(Instant.now());d.setNextAttempt(Instant.now());deliveries.save(d);audit(d,"ENQUEUED","SOURCE",null);return d.getDeliveryId();
    }
    @Transactional(readOnly=true) public List<String> due(){return deliveries.findDue(Instant.now(),PageRequest.of(0,50)).stream().map(NotificationDelivery::getDeliveryId).toList();}
    @Transactional public Optional<Prepared> prepare(String id) {
        var d=deliveries.lock(id).orElseThrow();var now=Instant.now();
        if("SENDING".equals(d.getStatus())){if(d.getLeaseUntil()!=null && d.getLeaseUntil().isAfter(now))return Optional.empty();d.setStatus("UNKNOWN");d.setErrorCode("DELIVERY_OUTCOME_UNKNOWN");audit(d,"UNKNOWN","WORKER",null);return Optional.empty();}
        if(d.getWithdrawnAt()!=null || !Set.of("READY","BLOCKED_CONFIGURATION").contains(d.getStatus()) || d.getNextAttempt().isAfter(now))return Optional.empty();
        if(!transport.configured()){d.setStatus("BLOCKED_CONFIGURATION");d.setErrorCode("SMTP_NOT_CONFIGURED");d.setNextAttempt(now.plusSeconds(300));return Optional.empty();}
        var c=new SendMailCommand(new SourceReference(d.getSourceKind(),d.getSourceId(),d.getSourceRevision()),new RecipientReference(d.getRecipientKind(),d.getRecipientId()),d.getTemplateKey(),d.getMerchantId(),d.getStoreId(),d.getGroupId());
        NotificationSource.Content content;
        try{if(c.groupId()!=null)requireGroup(c);content=adapter(c.source().kind()).resolve(c);}catch(RuntimeException ex){d.setStatus("BLOCKED_SOURCE");d.setErrorCode("SOURCE_REVALIDATION_REQUIRED");return Optional.empty();}
        if(content.email()==null || content.email().isBlank() || content.email().contains("\r") || content.email().contains("\n")){d.setStatus("BLOCKED_SOURCE");d.setErrorCode("VERIFIED_RECIPIENT_CONTACT_REQUIRED");return Optional.empty();}
        var rendered=c.groupId()!=null?renderer.render(library.config(d.getTemplateKey()),d.getTemplateKey(),content.variables(),content.actionUrl()):templates.render(new Pin(d.getTemplateVersionId(),d.getLayout(),d.getLayoutVersion()),d.getTemplateKey(),d.getMerchantId(),d.getStoreId(),content.variables(),content.actionUrl());
        d.setStatus("SENDING");d.setLeaseToken(UUID.randomUUID().toString());d.setLeaseUntil(now.plusSeconds(120));d.setAttempts(d.getAttempts()+1);audit(d,"SENDING","WORKER",null);
        return Optional.of(new Prepared(id,d.getLeaseToken(),content.email(),rendered));
    }
    @Transactional
    public boolean beginTransport(String id, String lease) {
        var delivery = deliveries.lock(id).orElseThrow();
        if (!"SENDING".equals(delivery.getStatus()) || !Objects.equals(lease, delivery.getLeaseToken())
                || delivery.getLeaseUntil() == null || !delivery.getLeaseUntil().isAfter(Instant.now())) return false;
        if (delivery.getWithdrawnAt() == null) return true;
        delivery.setStatus("CANCELLED");
        delivery.setLeaseUntil(null);
        delivery.setErrorCode("SOURCE_WITHDRAWN");
        audit(delivery, "CANCELLED_BEFORE_TRANSPORT", "WORKER", null);
        return false;
    }

    @Transactional
    public void outcome(String id, String lease, boolean sent) {
        var delivery = deliveries.lock(id).orElseThrow();
        entityManager.refresh(delivery, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!"SENDING".equals(delivery.getStatus()) || !Objects.equals(lease, delivery.getLeaseToken())) return;
        delivery.setStatus(sent ? "SENT" : "UNKNOWN");
        delivery.setErrorCode(sent ? null : "DELIVERY_OUTCOME_UNKNOWN");
        delivery.setLeaseUntil(null);
        if (sent) delivery.setSentAt(Instant.now());
        audit(delivery, sent ? "SENT" : "UNKNOWN", "WORKER", null);
        if (sent && delivery.getWithdrawnAt() != null
                && delivery.getTemplateKey() != TemplateKey.WORKING_RENEWAL_CANCELLED) {
            // Reconcile UNKNOWN: thư gốc thực ra đã gửi sau khi nguồn bị rút.
            audit(delivery, "WITHDRAWN_AFTER_SEND_NO_RECALL", "WORKER", null);
            enqueueCorrection(delivery);
        }
    }
    void audit(NotificationDelivery d,String action,String actor,String evidence){var a=new NotificationDeliveryAudit();a.setAuditId(UUID.randomUUID().toString());a.setDeliveryId(d.getDeliveryId());a.setAction(action);a.setActor(actor);a.setEvidenceReference(evidence);a.setOccurredAt(Instant.now());audits.save(a);}
    private static String hash(String s){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.GeneralSecurityException ex){throw new IllegalStateException(ex);}}
}
