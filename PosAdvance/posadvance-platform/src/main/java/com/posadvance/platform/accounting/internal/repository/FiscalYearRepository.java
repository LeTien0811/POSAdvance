package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.FiscalYear;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface FiscalYearRepository extends JpaRepository<FiscalYear, UUID> {
    Optional<FiscalYear> findByMerchantIdAndYearNumber(String merchantId, int yearNumber);
    Optional<FiscalYear> findByIdAndMerchantId(UUID id, String merchantId);
}
