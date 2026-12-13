package com.posadvance.platform.accounting.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.AccountingEventEnvelope;
import com.posadvance.platform.accounting.api.InboxMetricsDto;
import com.posadvance.platform.accounting.internal.entity.AccountingInboxEvent;
import com.posadvance.platform.accounting.internal.enums.InboxEventStatus;
import com.posadvance.platform.accounting.internal.enums.RedriveStatus;
import com.posadvance.platform.accounting.internal.exception.CrossTenantAccessException;
import com.posadvance.platform.accounting.internal.processor.AccountingEventProcessor;
import com.posadvance.platform.accounting.internal.processor.ProcessResult;
import com.posadvance.platform.accounting.internal.repository.AccountingAuditRepository;
import com.posadvance.platform.accounting.internal.repository.AccountingInboxEventRepository;
import com.posadvance.platform.accounting.internal.repository.AccountingQuarantineEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountingReconciliationService {

    private final AccountingInboxEventRepository inboxRepository;
    private final AccountingQuarantineEventRepository quarantineRepository;
    private final AccountingEventProcessor eventProcessor;
    private final ObjectMapper objectMapper;

    @Transactional
    public int recoverStuckLeases(int cutoffMinutes) {
        OffsetDateTime cutoff = OffsetDateTime.now().minusMinutes(cutoffMinutes > 0 ? cutoffMinutes : 5);
        List<AccountingInboxEvent> stuckEvents = inboxRepository.findByStatusAndLeaseUntilBefore(
                InboxEventStatus.PROCESSING, OffsetDateTime.now());

        int recoveredCount = 0;
        for (AccountingInboxEvent event : stuckEvents) {
            log.warn("Phát hiện event bị nghẽn lease (stuck in PROCESSING): eventId={}, merchantId={}, leaseUntil={}",
                    event.getEventId(), event.getMerchantId(), event.getLeaseUntil());
            event.markFailed("LEASE_TIMEOUT", "Quá thời gian xử lý cho phép (Worker có thể đã bị crash)", 2);
            inboxRepository.save(event);
            recoveredCount++;
        }

        if (recoveredCount > 0) {
            log.info("Đã phục hồi thành công {} events bị treo về trạng thái FAILED để thử lại", recoveredCount);
        }
        return recoveredCount;
    }

    @Transactional(readOnly = true)
    public InboxMetricsDto getMetrics(String merchantId) {
        long received;
        long processed;
        long processing;
        long failed;
        long permanentlyFailed;
        long quarantined;

        if (merchantId != null && !merchantId.isBlank()) {
            received = inboxRepository.countByMerchantIdAndStatus(merchantId, InboxEventStatus.RECEIVED);
            processed = inboxRepository.countByMerchantIdAndStatus(merchantId, InboxEventStatus.PROCESSED);
            processing = inboxRepository.countByMerchantIdAndStatus(merchantId, InboxEventStatus.PROCESSING);
            failed = inboxRepository.countByMerchantIdAndStatus(merchantId, InboxEventStatus.FAILED);
            permanentlyFailed = inboxRepository.countByMerchantIdAndStatus(merchantId, InboxEventStatus.PERMANENTLY_FAILED);
            quarantined = quarantineRepository.countByRedriveStatus(RedriveStatus.QUARANTINED);
        } else {
            received = inboxRepository.countByStatus(InboxEventStatus.RECEIVED);
            processed = inboxRepository.countByStatus(InboxEventStatus.PROCESSED);
            processing = inboxRepository.countByStatus(InboxEventStatus.PROCESSING);
            failed = inboxRepository.countByStatus(InboxEventStatus.FAILED);
            permanentlyFailed = inboxRepository.countByStatus(InboxEventStatus.PERMANENTLY_FAILED);
            quarantined = quarantineRepository.countByRedriveStatus(RedriveStatus.QUARANTINED);
        }

        return new InboxMetricsDto(merchantId, received, processed, processing, failed, permanentlyFailed, quarantined);
    }

    @Transactional
    public ProcessResult replayEvent(String actorMerchantId, String eventId, String actorId) {
        log.info("Yêu cầu Replay event: eventId={}, actorMerchantId={}, actorId={}", eventId, actorMerchantId, actorId);

        AccountingInboxEvent event = inboxRepository.findByEventId(eventId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sự kiện với eventId=" + eventId));

        // Kiểm tra bảo mật đa khách thuê (Multi-tenant check)
        if (actorMerchantId != null && !event.getMerchantId().equals(actorMerchantId)) {
            throw new CrossTenantAccessException(
                    "Từ chối Replay xuyên Tenant: Actor Merchant [" + actorMerchantId + 
                    "] không thể replay event của Merchant [" + event.getMerchantId() + "]");
        }

        if (event.getStatus() == InboxEventStatus.PROCESSED) {
            return ProcessResult.duplicateSkipped(eventId, "Sự kiện đã được xử lý thành công (PROCESSED), không thể replay ghi sổ lại");
        }

        try {
            AccountingEventEnvelope envelope = new AccountingEventEnvelope(
                    event.getEventId(),
                    event.getEventType(),
                    1,
                    event.getSchemaVersion(),
                    event.getSourceService(),
                    event.getAggregateType(),
                    event.getAggregateId(),
                    event.getAggregateVersion(),
                    event.getReceivedAt(),
                    event.getCorrelationId(),
                    event.getCausationId(),
                    event.getMerchantId(),
                    event.getStoreId(),
                    event.getRawPayload()
            );

            return eventProcessor.processEvent(envelope, event.getTopic(), event.getKafkaPartition(), event.getKafkaOffset());
        } catch (Exception e) {
            log.error("Replay thất bại cho eventId {}: {}", eventId, e.getMessage(), e);
            throw new IllegalStateException("Lỗi trong quá trình Replay sự kiện: " + e.getMessage(), e);
        }
    }
}

