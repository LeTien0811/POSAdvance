package com.posadvance.platform.accounting.internal.processor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.AccountingEventEnvelope;
import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.CreateJournalLineCommand;
import com.posadvance.platform.accounting.api.JournalEntryDto;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.accounting.internal.entity.AccountingInboxEvent;
import com.posadvance.platform.accounting.internal.entity.AccountingInboxJournalReference;
import com.posadvance.platform.accounting.internal.entity.AccountingQuarantineEvent;
import com.posadvance.platform.accounting.internal.enums.InboxEventStatus;
import com.posadvance.platform.accounting.internal.enums.QuarantineReason;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import com.posadvance.platform.accounting.internal.repository.AccountingInboxEventRepository;
import com.posadvance.platform.accounting.internal.repository.AccountingInboxJournalReferenceRepository;
import com.posadvance.platform.accounting.internal.repository.AccountingQuarantineEventRepository;
import com.posadvance.platform.accounting.internal.util.HashUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountingEventProcessor {

    private final AccountingInboxEventRepository inboxRepository;
    private final AccountingQuarantineEventRepository quarantineRepository;
    private final AccountingInboxJournalReferenceRepository inboxJournalRefRepository;
    private final PostingService postingService;
    private final ObjectMapper objectMapper;

    @Transactional
    public ProcessResult processEvent(AccountingEventEnvelope envelope, String topic, int partition, long offset) {
        log.info("Bắt đầu xử lý Accounting Event: eventId={}, eventType={}, merchantId={}, topic={}, offset={}",
                envelope.eventId(), envelope.eventType(), envelope.merchantId(), topic, offset);

        // 1. Kiểm tra tính hợp lệ cơ bản của Envelope
        if (envelope.eventId() == null || envelope.eventId().isBlank()) {
            quarantineRaw(topic, partition, offset, "EVENT_ID_EMPTY", "Thiếu eventId trong thông điệp", envelope.merchantId());
            return ProcessResult.quarantined("UNKNOWN", "Thông điệp thiếu eventId");
        }

        if (envelope.merchantId() == null || envelope.merchantId().isBlank()) {
            quarantineRaw(topic, partition, offset, envelope.eventId(), "Thiếu merchantId trong thông điệp", null);
            return ProcessResult.quarantined(envelope.eventId(), "Thông điệp thiếu merchantId");
        }

        if (envelope.payload() == null || envelope.payload().isBlank()) {
            quarantineRaw(topic, partition, offset, envelope.eventId(), "Payload trống", envelope.merchantId());
            return ProcessResult.quarantined(envelope.eventId(), "Payload trống");
        }

        // 2. Tính hash SHA-256 của payload
        String currentPayloadHash = HashUtils.sha256(envelope.payload());

        // 3. Kiểm tra Idempotency có nhận thức trạng thái (State-Aware Idempotency)
        Optional<AccountingInboxEvent> existingOpt = inboxRepository.findByEventId(envelope.eventId());
        AccountingInboxEvent inboxEvent;

        if (existingOpt.isPresent()) {
            inboxEvent = existingOpt.get();

            // Nếu đã PROCESSED: Kiểm tra toàn vẹn hash
            if (inboxEvent.getStatus() == InboxEventStatus.PROCESSED) {
                if (inboxEvent.getPayloadHash().equals(currentPayloadHash)) {
                    log.info("Idempotent Skip: Event {} đã được xử lý thành công trước đó (PROCESSED)", envelope.eventId());
                    return ProcessResult.duplicateSkipped(envelope.eventId(), "Event đã xử lý thành công (Idempotent Skip)");
                } else {
                    // Cùng eventId nhưng payload khác: XUNG ĐỘT TOÀN VẸN
                    log.error("XUNG ĐỘT DỮ LIỆU: Event {} đã tồn tại nhưng payload hash bị thay đổi! Hash cũ={}, Hash mới={}",
                            envelope.eventId(), inboxEvent.getPayloadHash(), currentPayloadHash);
                    quarantineEvent(envelope.eventId(), topic, partition, offset, envelope.payload(),
                            QuarantineReason.HASH_MISMATCH, "Phát hiện xung đột nội dung: eventId trùng nhưng payload khác", envelope.merchantId());
                    return ProcessResult.quarantined(envelope.eventId(), "Xung đột payload hash");
                }
            }

            // Nếu PERMANENTLY_FAILED: Bỏ qua để không chặn tiến trình
            if (inboxEvent.getStatus() == InboxEventStatus.PERMANENTLY_FAILED) {
                log.warn("Bỏ qua event {} do đã ở trạng thái PERMANENTLY_FAILED", envelope.eventId());
                return ProcessResult.permanentlyFailed(envelope.eventId(), "Event đã bị đánh dấu PERMANENTLY_FAILED");
            }

            // Nếu đang PROCESSING: Kiểm tra lease timeout
            if (inboxEvent.getStatus() == InboxEventStatus.PROCESSING) {
                if (!inboxEvent.isLeaseExpired()) {
                    log.warn("Event {} đang được xử lý bởi worker khác (lease còn hiệu lực đến {})", 
                            envelope.eventId(), inboxEvent.getLeaseUntil());
                    return ProcessResult.failed(envelope.eventId(), "Event đang được xử lý (Active Lease)");
                } else {
                    log.info("Phục hồi lease hết hạn cho event {}", envelope.eventId());
                    inboxEvent.startProcessing(5);
                }
            } else if (inboxEvent.getStatus() == InboxEventStatus.FAILED) {
                // Kiểm tra số lần thử lại
                if (inboxEvent.getRetryCount() >= inboxEvent.getMaxRetries()) {
                    inboxEvent.markPermanentlyFailed("MAX_RETRIES_EXCEEDED", "Đã vượt quá số lần thử lại tối đa");
                    inboxRepository.save(inboxEvent);
                    quarantineEvent(envelope.eventId(), topic, partition, offset, envelope.payload(),
                            QuarantineReason.PROCESSING_FAILURE, "Vượt quá giới hạn retry", envelope.merchantId());
                    return ProcessResult.permanentlyFailed(envelope.eventId(), "Vượt quá số lần thử lại");
                }
                inboxEvent.startProcessing(5);
            }
        } else {
            // Sự kiện mới hoàn toàn
            inboxEvent = new AccountingInboxEvent(
                    envelope.eventId(),
                    envelope.eventType(),
                    envelope.schemaVersion(),
                    envelope.sourceService() != null ? envelope.sourceService() : "UNKNOWN_SERVICE",
                    envelope.aggregateType() != null ? envelope.aggregateType() : "UNKNOWN_AGGREGATE",
                    envelope.aggregateId() != null ? envelope.aggregateId() : envelope.eventId(),
                    envelope.aggregateVersion(),
                    envelope.merchantId(),
                    envelope.storeId(),
                    envelope.correlationId(),
                    envelope.causationId(),
                    currentPayloadHash,
                    envelope.payload(),
                    topic,
                    partition,
                    offset
            );
            inboxEvent.startProcessing(5);
            inboxRepository.saveAndFlush(inboxEvent);
        }

        // 4. Thực thi Posting Rule theo loại sự kiện
        List<UUID> postedJournalIds = new ArrayList<>();
        try {
            switch (envelope.eventType()) {
                case "ACCOUNTING_TEST_SALE", "SYNTHETIC_SALE_EVENT" -> {
                    JournalEntryDto journal = handleSyntheticSaleEvent(envelope, inboxEvent);
                    if (journal != null) {
                        postedJournalIds.add(journal.getId());
                    }
                }
                case "SYNTHETIC_NON_POSTING_EVENT" -> {
                    log.info("Event {} là loại non-posting metadata. Bỏ qua ghi sổ.", envelope.eventId());
                    inboxEvent.markSkipped("Sự kiện không cấu hình định khoản kế toán");
                }
                case "SYNTHETIC_CORRUPT_EVENT", "SYNTHETIC_FAIL_EVENT" -> {
                    throw new IllegalArgumentException("Mô phỏng lỗi xử lý sự kiện: " + envelope.eventType());
                }
                default -> {
                    log.warn("Không tìm thấy Posting Rule tương ứng cho eventType={}. Tạm đánh dấu SKIPPED.", envelope.eventType());
                    inboxEvent.markSkipped("Chưa có posting rule cho eventType: " + envelope.eventType());
                }
            }

            // Nếu không phải SKIPPED thì chuyển PROCESSED
            if (inboxEvent.getStatus() == InboxEventStatus.PROCESSING) {
                inboxEvent.markProcessed();
            }
            inboxRepository.saveAndFlush(inboxEvent);

            return ProcessResult.success(envelope.eventId(), postedJournalIds, "Xử lý sự kiện thành công");

        } catch (DuplicateBusinessPostingException e) {
            log.warn("Phát hiện trùng lặp nghiệp vụ cho event {}: {}. Ghi nhận trạng thái hoàn tất lũy đẳng.", envelope.eventId(), e.getMessage());
            inboxEvent.markProcessed();
            inboxRepository.saveAndFlush(inboxEvent);
            return ProcessResult.duplicateSkipped(envelope.eventId(), "Nghiệp vụ đã được ghi sổ trước đó: " + e.getMessage());

        } catch (Exception e) {
            log.error("Lỗi khi xử lý event {}: {}", envelope.eventId(), e.getMessage(), e);
            inboxEvent.markFailed(e.getClass().getSimpleName(), e.getMessage(), 2);
            inboxRepository.saveAndFlush(inboxEvent);

            if (inboxEvent.getStatus() == InboxEventStatus.PERMANENTLY_FAILED) {
                quarantineEvent(envelope.eventId(), topic, partition, offset, envelope.payload(),
                        QuarantineReason.PROCESSING_FAILURE, e.getMessage(), envelope.merchantId());
                return ProcessResult.permanentlyFailed(envelope.eventId(), e.getMessage());
            }

            return ProcessResult.failed(envelope.eventId(), e.getMessage());
        }
    }

    private JournalEntryDto handleSyntheticSaleEvent(AccountingEventEnvelope envelope, AccountingInboxEvent inboxEvent) {
        try {
            JsonNode root = objectMapper.readTree(envelope.payload());
            BigDecimal subtotal = new BigDecimal(root.path("subtotalAmount").asText("0"));
            BigDecimal vat = new BigDecimal(root.path("vatAmount").asText("0"));
            BigDecimal total = new BigDecimal(root.path("totalAmount").asText("0"));
            String businessPostingKey = root.path("businessPostingKey").asText("SALE:" + envelope.aggregateId() + ":PRIMARY");

            UUID debitAccountId = UUID.fromString(root.path("debitAccountId").asText());
            UUID creditRevenueAccountId = UUID.fromString(root.path("creditRevenueAccountId").asText());

            List<CreateJournalLineCommand> lines = new ArrayList<>();
            lines.add(CreateJournalLineCommand.builder()
                    .accountId(debitAccountId)
                    .debitAmount(total)
                    .creditAmount(BigDecimal.ZERO)
                    .description("Thu tiền bán hàng")
                    .build());

            if (vat.compareTo(BigDecimal.ZERO) > 0 && root.has("creditVatAccountId")) {
                UUID creditVatAccountId = UUID.fromString(root.path("creditVatAccountId").asText());
                lines.add(CreateJournalLineCommand.builder()
                        .accountId(creditRevenueAccountId)
                        .debitAmount(BigDecimal.ZERO)
                        .creditAmount(subtotal)
                        .description("Doanh thu bán lẻ")
                        .build());
                lines.add(CreateJournalLineCommand.builder()
                        .accountId(creditVatAccountId)
                        .debitAmount(BigDecimal.ZERO)
                        .creditAmount(vat)
                        .description("Thuế GTGT đầu ra phải nộp")
                        .build());
            } else {
                lines.add(CreateJournalLineCommand.builder()
                        .accountId(creditRevenueAccountId)
                        .debitAmount(BigDecimal.ZERO)
                        .creditAmount(total)
                        .description("Doanh thu bán lẻ")
                        .build());
            }

            CreateJournalEntryCommand cmd = CreateJournalEntryCommand.builder()
                    .merchantId(envelope.merchantId())
                    .storeId(envelope.storeId())
                    .postingDate(LocalDate.now())
                    .businessPostingKey(businessPostingKey)
                    .sourceDocumentType(envelope.aggregateType())
                    .sourceDocumentId(envelope.aggregateId())
                    .correlationId(envelope.correlationId())
                    .description("Ghi sổ tự động từ sự kiện: " + envelope.eventId())
                    .actorId("ACCOUNTING_EVENT_PROCESSOR")
                    .lines(lines)
                    .build();

            JournalEntryDto result = postingService.postJournal(cmd);

            // Liên kết Inbox và Journal Entry
            AccountingInboxJournalReference ref = new AccountingInboxJournalReference(inboxEvent.getId(), result.getId(), "PRIMARY");
            inboxJournalRefRepository.save(ref);

            return result;
        } catch (DuplicateBusinessPostingException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Không thể phân tích hoặc xử lý synthetic sale event: " + e.getMessage(), e);
        }
    }

    private void quarantineRaw(String topic, int partition, long offset, String rawKey, String reason, String merchantId) {
        String quarantineKey = topic + ":" + partition + ":" + offset + ":" + rawKey;
        if (!quarantineRepository.existsByQuarantineKey(quarantineKey)) {
            AccountingQuarantineEvent q = new AccountingQuarantineEvent(
                    quarantineKey, topic, partition, offset, rawKey,
                    QuarantineReason.SCHEMA_VIOLATION, reason, merchantId
            );
            quarantineRepository.save(q);
        }
    }

    private void quarantineEvent(String eventId, String topic, int partition, long offset, String rawPayload,
                                QuarantineReason reason, String errorDetails, String merchantId) {
        String quarantineKey = topic + ":" + partition + ":" + offset + ":" + eventId;
        if (!quarantineRepository.existsByQuarantineKey(quarantineKey)) {
            AccountingQuarantineEvent q = new AccountingQuarantineEvent(
                    quarantineKey, topic, partition, offset, rawPayload,
                    reason, errorDetails, merchantId
            );
            quarantineRepository.save(q);
        }
    }
}

