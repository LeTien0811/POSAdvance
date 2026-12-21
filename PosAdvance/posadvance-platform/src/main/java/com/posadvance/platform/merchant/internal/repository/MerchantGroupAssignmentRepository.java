package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.internal.entity.MerchantGroupAssignment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MerchantGroupAssignmentRepository extends JpaRepository<MerchantGroupAssignment, String> {
    List<MerchantGroupAssignment> findByMerchantIdOrderByApprovedAtDesc(String merchantId);
    List<MerchantGroupAssignment> findByMerchantIdInAndStatus(java.util.Collection<String> merchantIds, String status);
    boolean existsByMerchantIdAndStatus(String merchantId, String status);
    List<MerchantGroupAssignment> findByGroupIdOrderByMerchantId(String groupId);

    @Query("""
            select distinct merchant.merchantId from Merchant merchant, MerchantGroupAssignment link
            where link.groupId = :groupId and link.merchantId = merchant.merchantId and link.status = 'ACTIVE'
              and merchant.status = 'ACTIVE'
              and not exists (select 1 from MerchantGroupAssignment other
                  where other.merchantId = merchant.merchantId and other.groupId <> :groupId
                    and (other.status = 'ACTIVE' or other.status is null))
            order by merchant.merchantId
            """)
    List<String> findActiveMerchantIds(@Param("groupId") String groupId);

    /** Administrative lifecycle only: do not use to discover operational workspaces. */
    @Query("""
            select distinct merchant.merchantId from Merchant merchant, MerchantGroupAssignment link
            where link.groupId = :groupId and link.merchantId = merchant.merchantId and link.status = 'ACTIVE'
              and merchant.status in ('ACTIVE', 'SUSPENDED')
              and merchant.merchantId = coalesce(:merchantId, merchant.merchantId)
              and not exists (select 1 from MerchantGroupAssignment other
                  where other.merchantId = merchant.merchantId and other.groupId <> :groupId
                    and (other.status = 'ACTIVE' or other.status is null))
            order by merchant.merchantId
            """)
    List<String> findLifecycleMerchantIds(@Param("groupId") String groupId, @Param("merchantId") String merchantId);
}
