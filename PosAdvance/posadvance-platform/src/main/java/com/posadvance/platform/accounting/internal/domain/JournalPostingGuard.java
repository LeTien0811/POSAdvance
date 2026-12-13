package com.posadvance.platform.accounting.internal.domain;

import com.posadvance.platform.accounting.internal.enums.PeriodLockStatus;
import com.posadvance.platform.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Guard nghiệp vụ DEC-12 cho ghi sổ: bút toán cân đối, mỗi dòng một phía,
 * ghi nhận (recognition) tách khỏi tiền mặt/hóa đơn, khóa kỳ một chiều và
 * cổng xác minh chế độ kế toán (legal gate) fail-closed.
 */
public final class JournalPostingGuard {

    private JournalPostingGuard() {}

    public record Line(BigDecimal debit, BigDecimal credit) {}

    /** Nguồn ghi nhận: ngày ghi nhận độc lập với ngày thu tiền/xuất hóa đơn. */
    public record Recognition(LocalDate recognitionDate, LocalDate cashDate, LocalDate invoiceDate,
                              String sourceModule, String sourceDocumentId) {}

    public static void validateBalanced(List<Line> lines) {
        if (lines == null || lines.size() < 2) {
            throw new BusinessException("JOURNAL_LINES_REQUIRED: Bút toán phải có tối thiểu 2 dòng");
        }
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (Line line : lines) {
            BigDecimal d = line.debit() == null ? BigDecimal.ZERO : line.debit();
            BigDecimal c = line.credit() == null ? BigDecimal.ZERO : line.credit();
            if (d.signum() < 0 || c.signum() < 0) {
                throw new BusinessException("JOURNAL_LINE_NEGATIVE: Dòng bút toán không được âm");
            }
            if ((d.signum() > 0) == (c.signum() > 0)) {
                throw new BusinessException("JOURNAL_LINE_ONE_SIDED: Mỗi dòng chỉ ghi Nợ hoặc Có và phải dương");
            }
            debit = debit.add(d);
            credit = credit.add(c);
        }
        if (debit.signum() == 0 || debit.compareTo(credit) != 0) {
            throw new BusinessException("JOURNAL_UNBALANCED: Tổng Nợ phải bằng tổng Có và lớn hơn 0");
        }
    }

    /** Không suy ngày ghi nhận từ tiền mặt/hóa đơn; thiếu nguồn thì từ chối. */
    public static LocalDate requireRecognitionDate(Recognition recognition) {
        if (recognition == null || recognition.recognitionDate() == null
                || recognition.sourceModule() == null || recognition.sourceModule().isBlank()
                || recognition.sourceDocumentId() == null || recognition.sourceDocumentId().isBlank()) {
            throw new BusinessException("RECOGNITION_SOURCE_REQUIRED: Thiếu ngày ghi nhận hoặc chứng từ nguồn; không suy từ ngày thu tiền/xuất hóa đơn");
        }
        return recognition.recognitionDate();
    }

    /** Khóa kỳ một chiều: OPEN -> SOFT_LOCKED -> HARD_LOCKED; không mở lại kỳ đã khóa cứng. */
    public static void validatePeriodTransition(PeriodLockStatus from, PeriodLockStatus to, String reason) {
        if (from == null || to == null || from == to) {
            throw new BusinessException("PERIOD_TRANSITION_INVALID: Chuyển trạng thái kỳ không hợp lệ");
        }
        boolean allowed = (from == PeriodLockStatus.OPEN)
                || (from == PeriodLockStatus.SOFT_LOCKED && to == PeriodLockStatus.HARD_LOCKED);
        if (!allowed) {
            throw new BusinessException("PERIOD_LOCK_IRREVERSIBLE: Không mở lại/hạ mức kỳ đã khóa");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("PERIOD_LOCK_REASON_REQUIRED: Khóa kỳ phải có lý do");
        }
    }

    /**
     * COA/mapping chỉ dùng khi chế độ đã xác minh nguồn pháp lý; chưa xác minh
     * thì fail-closed, không tự khẳng định tuân thủ (legal gate DEC-12).
     */
    public static void requireVerifiedRegime(boolean verified, String legalSourceReference) {
        if (!verified || legalSourceReference == null || legalSourceReference.isBlank()) {
            throw new BusinessException("ACCOUNTING_REGIME_UNVERIFIED: Chế độ kế toán/COA chưa xác minh nguồn pháp lý; chặn xuất chính thức");
        }
    }
}
