package com.posadvance.platform.price.internal.repository;

import com.posadvance.platform.price.internal.entity.PromotionClaimRelease;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Repository ledger release promotion — chỉ thêm/đọc, không sửa dòng đã ghi. */
public interface PromotionClaimReleaseRepository extends JpaRepository<PromotionClaimRelease, String> {
    Optional<PromotionClaimRelease> findByPromotionClaimIdAndReturnId(
            String promotionClaimId, String returnId);

    List<PromotionClaimRelease> findByMerchantIdAndReturnId(String merchantId, String returnId);
}
