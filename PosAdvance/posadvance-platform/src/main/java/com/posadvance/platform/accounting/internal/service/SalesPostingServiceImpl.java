package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.CreateJournalLineCommand;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Định khoản bán hàng thu tiền ngay (bản giới hạn, mapping DEC-ACC-03 sau):
 * Nợ 1111/1121 = tổng thu; Có 5111 doanh thu chưa VAT; Có 33311 VAT đầu ra.
 *
 * DEC-ACC-02 — tính toàn vẹn nghĩa vụ ghi sổ:
 * 1) Chỉ khi ACCOUNTING hiệu lực với Merchant mới tạo nghĩa vụ; chưa kích
 *    hoạt thì không nghĩa vụ, không ghi sổ. Có COA thôi chưa đủ quyền ghi sổ.
 * 2) Nghĩa vụ PENDING ghi nguyên tử trong transaction thanh toán của caller;
 *    lỗi lưu nghĩa vụ KHÔNG bị nuốt — ném ra để transaction nghiệp vụ rollback,
 *    tránh commit đơn mà mất nghĩa vụ.
 * 3) Ghi sổ chạy ở ranh giới cô lập: PostingService.postJournal là
 *    REQUIRES_NEW (đã verify), nên lỗi ghi sổ không đánh dấu rollback-only
 *    transaction thanh toán; kết quả POSTED/FAILED cập nhật ở transaction
 *    riêng (REQUIRES_NEW qua TransactionTemplate).
 * 4) POSTED luôn kèm journal_id thật; trùng businessPostingKey thì tra
 *    bút toán hiện có. Không bao giờ hạ POSTED xuống FAILED (guard status).
 * 5) recognition_date gốc được lưu và dùng lại khi retry.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SalesPostingServiceImpl implements SalesPostingApi {

    private final PostingService postingService;
    private final JdbcTemplate jdbcTemplate;
    private final GroupCapabilityApi groupCapabilityApi;
    private final OrganizationBranchApi organizationBranchApi;
    private final PlatformTransactionManager transactionManager;

    @Override
    public void postPaidSale(String merchantId, String storeId, String orderId,
                             BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                             boolean cashPayment, String actorId, LocalDate recognitionDate) {
        if (totalAmount == null || totalAmount.signum() <= 0) return;
        if (!accountingEffective(merchantId, storeId)) {
            // ACCOUNTING chưa hiệu lực: bán hàng bình thường, không nghĩa vụ.
            return;
        }
        LocalDate recognition = recognitionDate == null
                ? LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")) : recognitionDate;
        String eventKey = "SALE:" + orderId + ":PRIMARY";

        // Bước 1: nghĩa vụ PENDING nguyên tử cùng transaction thanh toán.
        // Không catch: lưu thất bại phải làm rollback cả giao dịch nguồn.
        insertPendingObligation(merchantId, storeId, orderId, eventKey, recognition,
                totalAmount, vatAmount, cashPayment, actorId);

        // Bước 2 chạy SAU khi transaction thanh toán commit: nghĩa vụ PENDING
        // phải nhìn thấy được từ transaction riêng cập nhật POSTED/FAILED, và
        // không ghi sổ cho đơn có thể bị rollback. Không có transaction đang
        // hoạt động (gọi ngoài luồng thanh toán/retry) thì chạy ngay.
        Runnable posting = () -> executePosting(merchantId, storeId, orderId, eventKey,
                totalAmount, vatAmount, cashPayment, actorId, recognition);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { posting.run(); }
            });
        } else {
            posting.run();
        }
    }

    private void executePosting(String merchantId, String storeId, String orderId, String eventKey,
                                BigDecimal totalAmount, BigDecimal vatAmount, boolean cashPayment,
                                String actorId, LocalDate recognition) {
        BigDecimal vat = vatAmount == null ? BigDecimal.ZERO : vatAmount;
        BigDecimal revenue = totalAmount.subtract(vat);
        List<CreateJournalLineCommand> lines = new ArrayList<>();
        lines.add(line(cashPayment ? "1111" : "1121", totalAmount, BigDecimal.ZERO, "Thu tiền bán hàng"));
        lines.add(line("5111", BigDecimal.ZERO, revenue, "Doanh thu bán lẻ hàng hóa"));
        if (vat.signum() > 0) lines.add(line("33311", BigDecimal.ZERO, vat, "Thuế GTGT đầu ra phải nộp"));
        try {
            var journal = postingService.postJournal(CreateJournalEntryCommand.builder()
                    .merchantId(merchantId).storeId(storeId)
                    .postingDate(recognition).entryDate(recognition)
                    .businessPostingKey(eventKey)
                    .sourceModule("ORDER").sourceDocumentType("ORDER").sourceDocumentId(orderId)
                    .description("Ghi sổ bán hàng đơn " + orderId)
                    .actorId(actorId == null ? "SYSTEM" : actorId)
                    .lines(lines).build());
            markPosted(eventKey, journal.getId());
        } catch (DuplicateBusinessPostingException e) {
            // Đã ghi sổ trước đó: tra bút toán thật để đóng nghĩa vụ POSTED.
            var existing = postingService.getJournalEntryByBusinessKey(merchantId, eventKey);
            if (existing.isPresent()) {
                markPosted(eventKey, existing.get().getId());
            } else {
                // Trùng key mà không tra được bút toán: ghi FAILED kèm lý do
                // để đối soát, không để PENDING trống failure_reason.
                markFailed(eventKey, "Trùng businessPostingKey nhưng không tìm thấy bút toán: " + eventKey);
            }
        } catch (Exception e) {
            // Nghĩa vụ FAILED bền vững để đối soát/retry; không chặn thanh toán
            // đã commit nghĩa vụ PENDING, nhưng cũng không chỉ log.
            log.warn("Ghi sổ thất bại orderId={} merchantId={}: {}", orderId, merchantId, e.getMessage());
            markFailed(eventKey, e.getMessage());
        }
    }

    /** ACCOUNTING hiệu lực theo Merchant (cô lập từng Merchant, DEC-GRAD-09). */
    private boolean accountingEffective(String merchantId, String storeId) {
        return organizationBranchApi.findActiveMerchantBranch(merchantId)
                .map(branch -> groupCapabilityApi.state(branch.groupId(), merchantId, storeId,
                        GroupCapabilityApi.Capability.ACCOUNTING).effective())
                .orElse(false);
    }

    // Snapshot số tiền/phương thức thu tại thời điểm phát sinh nghĩa vụ:
    // retry dựng lại giao dịch gốc từ snapshot bất biến này, không đọc lại
    // Order hiện tại (đơn có thể đã bị trả hàng/điều chỉnh sau đó).
    // ON CONFLICT DO NOTHING giữ snapshot đầu tiên, không ghi đè lịch sử.
    private void insertPendingObligation(String merchantId, String storeId, String orderId,
                                         String eventKey, LocalDate recognition,
                                         BigDecimal totalAmount, BigDecimal vatAmount,
                                         boolean cashPayment, String actorId) {
        jdbcTemplate.update("""
                INSERT INTO accounting_schema.posting_obligations
                    (merchant_id, store_id, source_type, source_id, event_key, status,
                     recognition_date, total_amount, vat_amount, cash_payment, actor_id)
                VALUES (?, ?, 'ORDER', ?, ?, 'PENDING', ?, ?, ?, ?, ?)
                ON CONFLICT (event_key) DO NOTHING
                """, merchantId, storeId, orderId, eventKey, recognition,
                totalAmount, vatAmount, cashPayment, actorId);
    }

    /** Cập nhật ở transaction riêng; không hạ POSTED, POSTED phải có journal. */
    private void markPosted(String eventKey, UUID journalId) {
        requiresNew().executeWithoutResult(tx -> jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET status = 'POSTED', journal_id = ?, failure_reason = NULL, updated_at = now()
                WHERE event_key = ? AND status <> 'POSTED'
                """, journalId, eventKey));
    }

    private void markFailed(String eventKey, String reason) {
        requiresNew().executeWithoutResult(tx -> jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET status = 'FAILED', failure_reason = ?, retry_count = retry_count + 1, updated_at = now()
                WHERE event_key = ? AND status <> 'POSTED'
                """, reason, eventKey));
    }

    private TransactionTemplate requiresNew() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private CreateJournalLineCommand line(String code, BigDecimal debit, BigDecimal credit, String desc) {
        return CreateJournalLineCommand.builder().accountCode(code)
                .debitAmount(debit).creditAmount(credit).description(desc).build();
    }
}
