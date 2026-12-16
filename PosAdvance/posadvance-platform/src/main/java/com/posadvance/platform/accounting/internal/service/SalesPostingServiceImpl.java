package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.CreateJournalLineCommand;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Định khoản bán hàng thu tiền ngay theo TT99:
 * Nợ 1111 (tiền mặt) / 1121 (ngân hàng) = tổng thanh toán;
 * Có 5111 doanh thu bán lẻ (chưa VAT); Có 33311 VAT đầu ra.
 * Phần không chịu thuế/ngoài phạm vi nằm trong doanh thu vì snapshot đơn
 * chỉ tách taxableBase + vatAmount; tổng Có luôn bằng tổng Nợ.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SalesPostingServiceImpl implements SalesPostingApi {

    private final PostingService postingService;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void postPaidSale(String merchantId, String storeId, String orderId,
                             BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                             boolean cashPayment, String actorId) {
        if (totalAmount == null || totalAmount.signum() <= 0) return;
        BigDecimal vat = vatAmount == null ? BigDecimal.ZERO : vatAmount;
        BigDecimal revenue = totalAmount.subtract(vat);
        List<CreateJournalLineCommand> lines = new ArrayList<>();
        lines.add(line(cashPayment ? "1111" : "1121", totalAmount, BigDecimal.ZERO, "Thu tiền bán hàng"));
        lines.add(line("5111", BigDecimal.ZERO, revenue, "Doanh thu bán lẻ hàng hóa"));
        if (vat.signum() > 0) lines.add(line("33311", BigDecimal.ZERO, vat, "Thuế GTGT đầu ra phải nộp"));
        String eventKey = "SALE:" + orderId + ":PRIMARY";
        try {
            var journal = postingService.postJournal(CreateJournalEntryCommand.builder()
                    .merchantId(merchantId).storeId(storeId)
                    .postingDate(LocalDate.now()).entryDate(LocalDate.now())
                    .businessPostingKey(eventKey)
                    .sourceModule("ORDER").sourceDocumentType("ORDER").sourceDocumentId(orderId)
                    .description("Ghi sổ bán hàng đơn " + orderId)
                    .actorId(actorId == null ? "SYSTEM" : actorId)
                    .lines(lines).build());
            // DEC-ACC-02: ghi sổ thành công thì đóng nghĩa vụ (nếu từng tồn tại).
            recordObligation(merchantId, storeId, orderId, eventKey, "POSTED", null,
                    journal == null ? null : journal.getId());
        } catch (DuplicateBusinessPostingException e) {
            // Retry thanh toán: bút toán đã tồn tại, giữ nguyên tính lũy đẳng.
            log.info("Bút toán bán hàng đã tồn tại cho orderId={}, bỏ qua", orderId);
            recordObligation(merchantId, storeId, orderId, eventKey, "POSTED", null, null);
        } catch (Exception e) {
            // DEC-ACC-02: không chặn thanh toán nhưng KHÔNG chỉ log — lưu nghĩa vụ
            // bền vững FAILED để đối soát/thử lại, tránh mất nghĩa vụ ghi sổ âm thầm.
            log.warn("Không ghi sổ được cho orderId={} merchantId={}: {}", orderId, merchantId, e.getMessage());
            recordObligation(merchantId, storeId, orderId, eventKey, "FAILED", e.getMessage(), null);
        }
    }

    /**
     * Upsert nghĩa vụ ghi sổ theo event_key duy nhất. Chạy trong transaction
     * của luồng thanh toán nên nghĩa vụ commit cùng trạng thái đơn; thử lại
     * tăng retry_count thay vì tạo bản ghi trùng.
     */
    private void recordObligation(String merchantId, String storeId, String orderId, String eventKey,
                                  String status, String failureReason, java.util.UUID journalId) {
        try {
            jdbcTemplate.update("""
                    INSERT INTO accounting_schema.posting_obligations
                        (merchant_id, store_id, source_type, source_id, event_key, status,
                         failure_reason, journal_id)
                    VALUES (?, ?, 'ORDER', ?, ?, ?, ?, ?)
                    ON CONFLICT (event_key) DO UPDATE SET
                        status = EXCLUDED.status,
                        failure_reason = EXCLUDED.failure_reason,
                        journal_id = COALESCE(EXCLUDED.journal_id, posting_obligations.journal_id),
                        retry_count = posting_obligations.retry_count
                            + CASE WHEN EXCLUDED.status = 'FAILED' THEN 1 ELSE 0 END,
                        updated_at = now()
                    """, merchantId, storeId, orderId, eventKey, status, failureReason, journalId);
        } catch (Exception ex) {
            // Bảng nghĩa vụ chưa migrate ở môi trường cũ: không làm hỏng thanh toán,
            // nhưng phải lộ rõ trong log để vận hành xử lý.
            log.error("Không lưu được nghĩa vụ ghi sổ eventKey={}: {}", eventKey, ex.getMessage());
        }
    }

    private CreateJournalLineCommand line(String code, BigDecimal debit, BigDecimal credit, String desc) {
        return CreateJournalLineCommand.builder().accountCode(code)
                .debitAmount(debit).creditAmount(credit).description(desc).build();
    }
}
