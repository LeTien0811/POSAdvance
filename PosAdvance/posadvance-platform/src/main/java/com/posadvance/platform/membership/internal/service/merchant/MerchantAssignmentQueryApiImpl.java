package com.posadvance.platform.membership.internal.service.merchant;

import com.posadvance.platform.membership.api.dto.MemberAssignment;
import com.posadvance.platform.membership.api.merchant.MerchantAssignmentQueryApi;
import com.posadvance.platform.membership.internal.repository.merchant.MerchantAssignmentQueryRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MerchantAssignmentQueryApiImpl implements MerchantAssignmentQueryApi {
    private final MerchantAssignmentQueryRepository assignments;
    private final MerchantQueryApi merchants;

    @Override
    public List<MemberAssignment> findWorkingAssignmentsForMerchant(String merchantId) {
        if (!isActiveMerchant(merchantId)) {
            return List.of();
        }
        return assignments.findWorkingForMerchant(merchantId);
    }

    @Override
    public Optional<MemberAssignment> findWorkingMerchantAssignment(String membershipId, String merchantId) {
        if (membershipId == null || membershipId.isBlank() || !isActiveMerchant(merchantId)) {
            return Optional.empty();
        }
        return assignments.findWorking(membershipId, merchantId, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<MemberAssignment> lockWorkingMerchantAssignment(String membershipId, String merchantId) {
        if (membershipId == null || membershipId.isBlank() || !isActiveMerchant(merchantId)) {
            return Optional.empty();
        }
        return assignments.findWorking(membershipId, merchantId, true);
    }

    private boolean isActiveMerchant(String merchantId) {
        return merchantId != null && !merchantId.isBlank()
                && merchants.findById(merchantId).filter(merchant -> merchant.isActive()).isPresent();
    }
}
