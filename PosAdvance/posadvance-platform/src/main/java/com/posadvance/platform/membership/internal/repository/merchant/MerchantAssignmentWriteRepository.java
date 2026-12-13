package com.posadvance.platform.membership.internal.repository.merchant;

import com.posadvance.platform.membership.internal.entity.MemberMerchantAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantAssignmentWriteRepository extends JpaRepository<MemberMerchantAssignment, String> {
    boolean existsByMerchantIdAndMembershipTypeAndWorkingStatus(String merchantId, String membershipType,
            String workingStatus);
}
