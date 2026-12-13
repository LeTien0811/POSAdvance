package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.internal.domain.JournalPostingGuard;
import com.posadvance.platform.accounting.internal.entity.AccountingPeriod;
import com.posadvance.platform.accounting.internal.entity.FiscalYear;
import com.posadvance.platform.accounting.internal.enums.PeriodLockStatus;
import com.posadvance.platform.accounting.internal.exception.AccountingPeriodClosedException;
import com.posadvance.platform.accounting.internal.repository.AccountingPeriodRepository;
import com.posadvance.platform.accounting.internal.repository.FiscalYearRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountingPeriodService {

    private final FiscalYearRepository fiscalYearRepository;
    private final AccountingPeriodRepository accountingPeriodRepository;

    /**
     * Tìm hoặc tự động khởi tạo Năm tài chính cho Merchant.
     */
    @Transactional
    public FiscalYear getOrCreateFiscalYear(String merchantId, int yearNumber) {
        Optional<FiscalYear> existing = fiscalYearRepository.findByMerchantIdAndYearNumber(merchantId, yearNumber);
        if (existing.isPresent()) {
            return existing.get();
        }

        LocalDate startDate = LocalDate.of(yearNumber, 1, 1);
        LocalDate endDate = LocalDate.of(yearNumber, 12, 31);
        FiscalYear fiscalYear = new FiscalYear(merchantId, yearNumber, startDate, endDate);
        return fiscalYearRepository.save(fiscalYear);
    }

    /**
     * Tìm hoặc tự động khởi tạo Kỳ kế toán hàng tháng (ví dụ '2026-07') cho Merchant.
     */
    @Transactional
    public AccountingPeriod getOrCreateMonthlyPeriod(String merchantId, String storeId, LocalDate date) {
        int year = date.getYear();
        int month = date.getMonthValue();
        String periodCode = String.format("%04d-%02d", year, month);

        Optional<AccountingPeriod> existing = accountingPeriodRepository.findByMerchantIdAndPeriodCode(merchantId, periodCode);
        if (existing.isPresent()) {
            return existing.get();
        }

        FiscalYear fiscalYear = getOrCreateFiscalYear(merchantId, year);
        YearMonth ym = YearMonth.of(year, month);
        LocalDate startDate = ym.atDay(1);
        LocalDate endDate = ym.atEndOfMonth();

        AccountingPeriod period = new AccountingPeriod(
                merchantId,
                storeId, // có thể null đối với kỳ cấp doanh nghiệp
                fiscalYear.getId(),
                month,
                periodCode,
                startDate,
                endDate
        );
        return accountingPeriodRepository.save(period);
    }

    /**
     * Xác thực kỳ kế toán hợp lệ cho một ngày ghi sổ. Ném ngoại lệ nếu kỳ đóng hoặc bị khóa.
     */
    @Transactional(readOnly = true)
    public AccountingPeriod validatePeriodForPosting(String merchantId, String storeId, LocalDate postingDate) {
        int year = postingDate.getYear();
        int month = postingDate.getMonthValue();
        String periodCode = String.format("%04d-%02d", year, month);

        AccountingPeriod period = accountingPeriodRepository.findByMerchantIdAndPeriodCode(merchantId, periodCode)
                .orElseThrow(() -> new AccountingPeriodClosedException(periodCode, "NOT_FOUND"));

        if (!period.isOpen()) {
            throw new AccountingPeriodClosedException(periodCode, period.getLockStatus().name());
        }

        return period;
    }

    /**
     * Khóa kỳ kế toán (SOFT_LOCKED hoặc HARD_LOCKED).
     */
    @Transactional
    public AccountingPeriod lockPeriod(String merchantId, String periodCode, PeriodLockStatus status) {
        AccountingPeriod period = accountingPeriodRepository.findByMerchantIdAndPeriodCode(merchantId, periodCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kỳ kế toán: " + periodCode));

        JournalPostingGuard.validatePeriodTransition(period.getLockStatus(), status, "lockPeriod");
        period.setLockStatus(status);
        if (status == PeriodLockStatus.HARD_LOCKED) {
            period.setClosed(true);
        }
        return accountingPeriodRepository.save(period);
    }
}
