package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.api.dto.MerchantDuplicateView;
import com.posadvance.platform.merchant.internal.entity.Merchant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MerchantRepository extends JpaSpecificationExecutor<Merchant>, JpaRepository<Merchant, String> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Merchant m where m.merchantId=:id")
    Optional<Merchant> lockForAuthorization(String id);

    Optional<Merchant> findByMerchantId(String merchantId);

    Optional<Merchant> findByStatus(String Status);

    Optional<Merchant> findByTaxCode(String taxCode);

    boolean existsByMerchantId(String merchantId);

    boolean existsByTaxCode(String taxCode);

    boolean existsByEmail(String email);

    boolean existsByLegalName(String legalName);

    @Query("""
                        select new com.posadvance.platform.merchant.api.dto.MerchantDuplicateView(
                m.taxCode, m.legalName, m.email, m.phone
            ) from Merchant m
                        where
                            (:legalName is not null and lower(trim(m.legalName)) = :legalName)
                    """)
    List<MerchantDuplicateView> existsDuplicate(String legalName);
}
