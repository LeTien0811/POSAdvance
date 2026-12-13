package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountingPeriodRepository extends JpaRepository<AccountingPeriod, UUID> {
    Optional<AccountingPeriod> findByMerchantIdAndPeriodCode(String merchantId, String periodCode);
    Optional<AccountingPeriod> findByIdAndMerchantId(UUID id, String merchantId);

    @Query("SELECT p FROM AccountingPeriod p WHERE p.merchantId = :merchantId AND :date BETWEEN p.startDate AND p.endDate AND (p.storeId IS NULL OR p.storeId = :storeId)")
    Optional<AccountingPeriod> findByMerchantAndDateAndStore(@Param("merchantId") String merchantId, 
                                                            @Param("date") LocalDate date, 
                                                            @Param("storeId") String storeId);

    @Query("SELECT p FROM AccountingPeriod p WHERE p.merchantId = :merchantId AND :date BETWEEN p.startDate AND p.endDate AND p.storeId IS NULL")
    Optional<AccountingPeriod> findEnterprisePeriodByDate(@Param("merchantId") String merchantId, 
                                                         @Param("date") LocalDate date);
}
