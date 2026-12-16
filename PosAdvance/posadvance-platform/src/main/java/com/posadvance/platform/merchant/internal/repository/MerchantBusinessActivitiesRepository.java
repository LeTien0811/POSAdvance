package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.internal.entity.MerchantBusinessActivities;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;

@Repository
public interface MerchantBusinessActivitiesRepository extends JpaRepository<MerchantBusinessActivities, String> {
        @Query("SELECT m.activitiesId FROM MerchantBusinessActivities m WHERE m.merchantId = :merchantId")
        List<String> findActivitiesIdByMerchantId(@Param("merchantId") String merchantId);

        boolean existsByMerchantIdAndIsPrimaryTrue(String merchantId);

        List<MerchantBusinessActivities> findByMerchantId(String merchantId);

        boolean existsByMerchantIdAndActivitiesId(String merchantId, String activitiesId);

        @Query("""
                        SELECT DISTINCT m.activitiesId
                        FROM MerchantBusinessActivities m, BusinessActivities a
                        WHERE m.activitiesId = a.activitiesId
                          AND m.merchantId = :merchantId
                          AND a.status = 'ACTIVE'
                        """)
        Set<String> findActiveActivityIds(
                        @Param("merchantId") String merchantId);
}
