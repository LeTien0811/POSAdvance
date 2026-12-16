package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.CreateJournalLineCommand;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
        try {
            postingService.postJournal(CreateJournalEntryCommand.builder()
                    .merchantId(merchantId).storeId(storeId)
                    .postingDate(LocalDate.now()).entryDate(LocalDate.now())
                    .businessPostingKey("SALE:" + orderId + ":PRIMARY")
                    .sourceModule("ORDER").sourceDocumentType("ORDER").sourceDocumentId(orderId)
                    .description("Ghi sổ bán hàng đơn " + orderId)
                    .actorId(actorId == null ? "SYSTEM" : actorId)
                    .lines(lines).build());
        } catch (DuplicateBusinessPostingException e) {
            // Retry thanh toán: bút toán đã tồn tại, giữ nguyên tính lũy đẳng.
            log.info("Bút toán bán hàng đã tồn tại cho orderId={}, bỏ qua", orderId);
        } catch (Exception e) {
            // Chưa thiết lập COA/kỳ đóng: không chặn thanh toán, ghi cảnh báo để đối soát.
            log.warn("Không ghi sổ được cho orderId={} merchantId={}: {}", orderId, merchantId, e.getMessage());
        }
    }

    private CreateJournalLineCommand line(String code, BigDecimal debit, BigDecimal credit, String desc) {
        return CreateJournalLineCommand.builder().accountCode(code)
                .debitAmount(debit).creditAmount(credit).description(desc).build();
    }
}
