package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.PromotionChangeAudit;

/**
 * Audit append-only của chương trình khuyến mãi (V5_147). Chỉ ghi
 * thêm trong cùng transaction với thay đổi và đọc lịch sử theo
 * chương trình; trigger DB chặn UPDATE/DELETE.
 */
@Repository
public interface PromotionChangeAuditRepository
        extends JpaRepository<PromotionChangeAudit, String> {

    Page<PromotionChangeAudit> findByMerchantIdAndPromotionIdOrderByCreatedAtDesc(
            String merchantId, String promotionId, Pageable pageable);
}
