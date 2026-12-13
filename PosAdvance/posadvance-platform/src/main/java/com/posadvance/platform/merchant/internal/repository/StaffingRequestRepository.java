package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.internal.entity.StaffingRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StaffingRequestRepository extends JpaRepository<StaffingRequest, String> {
    List<StaffingRequest> findByMerchantId(String merchantId);
}
