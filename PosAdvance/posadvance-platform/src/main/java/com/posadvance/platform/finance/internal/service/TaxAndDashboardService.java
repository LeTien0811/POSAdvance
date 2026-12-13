package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.finance.internal.entity.MonthlyTaxReport;
import com.posadvance.platform.finance.internal.repository.MonthlyTaxReportRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Service managing monthly tax estimation and report history.
 * NOTE: The 1.5% tax rule (1% VAT + 0.5% TNCN) is PROVISIONAL and preserved as existing behavior
 * for backward compatibility until formal business accounting/e-invoice rules are finalized.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaxAndDashboardService {

    private final PaymentTransactionRepository transactionRepository;
    private final MonthlyTaxReportRepository taxReportRepository;

    @Transactional(readOnly = true)
    public BigDecimal getCurrentMonthRevenue(String storeID) {
        LocalDate startOfMonth = LocalDate.now().withDayOfMonth(1);
        Timestamp startDate = Timestamp.valueOf(startOfMonth.atStartOfDay());
        BigDecimal total = transactionRepository.sumSuccessfulAmountByStoreIdSince(storeID, startDate);
        return total != null ? total : BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public MonthlyTaxReport getTaxPreview(String storeID) {
        BigDecimal currentRevenue = getCurrentMonthRevenue(storeID);
        // Provisional 1.5% tax total (1% VAT + 0.5% TNCN) preserved for compatibility
        BigDecimal taxAmount = currentRevenue.multiply(new BigDecimal("0.015"));
        String monthYear = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));

        return taxReportRepository.findByStoreIdAndMonthYear(storeID, monthYear)
                .orElse(MonthlyTaxReport.builder()
                        .storeId(storeID)
                        .monthYear(monthYear)
                        .totalRevenue(currentRevenue)
                        .taxAmount(taxAmount)
                        .status("DRAFT")
                        .build());
    }

    @Transactional(readOnly = true)
    public List<MonthlyTaxReport> getTaxHistory(String storeID) {
        return taxReportRepository.findAllByStoreIdOrderByMonthYearDesc(storeID);
    }
}
