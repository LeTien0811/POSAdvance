package com.posadvance.platform.finance.internal.repository;

import com.posadvance.platform.finance.internal.entity.MonthlyTaxReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MonthlyTaxReportRepository extends JpaRepository<MonthlyTaxReport, UUID> {

    Optional<MonthlyTaxReport> findByStoreIdAndMonthYear(String storeId, String monthYear);

    default Optional<MonthlyTaxReport> findByStoreIDAndMonthYear(String storeID, String monthYear) {
        return findByStoreIdAndMonthYear(storeID, monthYear);
    }

    List<MonthlyTaxReport> findAllByStoreIdOrderByMonthYearDesc(String storeId);

    default List<MonthlyTaxReport> findAllByStoreIDOrderByMonthYearDesc(String storeID) {
        return findAllByStoreIdOrderByMonthYearDesc(storeID);
    }
}
