package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.PromotionClaimApi;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionClaim;
import com.posadvance.platform.price.internal.entity.PromotionClaimRelease;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionClaimReleaseRepository;
import com.posadvance.platform.price.internal.repository.PromotionClaimRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;

/**
 * Chốt ngân sách khuyến mãi nguyên tử (Đợt 5 Commit 2a): khóa hàng
 * Promotion, kiểm tra hiệu lực [startsAt, endsAt), cập nhật
 * budget_claimed_amount có điều kiện không vượt budget_amount, ghi
 * claim duy nhất theo (promotion, sourceType, sourceId) để retry
 * không trừ hai lần. Hạn mức thật là ngân sách; kế hoạch Mục 10.2
 * viết max_claims/claimed_count nhưng source không có hai cột đó.
 *
 * <p>Release chỉ cho hủy trước hoàn tất/thanh toán thất bại/frozen
 * hết hạn, idempotent theo (claimId, releaseRef) qua ledger
 * promotion_claim_releases hiện hữu (return_id = releaseRef).
 * Trả hàng sau hoàn tất không hoàn suất theo quyết định Đợt 5
 * Mục 2.7, supersede cơ chế hoàn ngân sách khi trả hàng của
 * DEC-08 cũ; {@link #releasePartialForSource} không release nữa.</p>
 */
@Service
@RequiredArgsConstructor
public class PromotionClaimService implements PromotionClaimApi {

    private final PromotionRepository promotionRepository;
    private final PromotionClaimRepository claimRepository;
    private final PromotionClaimReleaseRepository releaseRepository;

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    private static BigDecimal releasedOf(PromotionClaim claim) {
        return claim.getReleasedAmount() == null ? BigDecimal.ZERO : claim.getReleasedAmount();
    }

    private static ClaimView view(PromotionClaim c) {
        BigDecimal released = releasedOf(c);
        return new ClaimView(c.getId(), c.getPromotionId(), c.getMerchantId(),
                c.getSourceType(), c.getSourceId(), c.getDiscountAmount(), released,
                c.getDiscountAmount().subtract(released), c.getStatus());
    }

    private static String statusFor(PromotionClaim claim) {
        BigDecimal released = releasedOf(claim);
        if (released.compareTo(claim.getDiscountAmount()) >= 0) {
            return "RELEASED";
        }
        return released.signum() > 0 ? "PARTIALLY_RELEASED" : "CLAIMED";
    }

    /**
     * Hoàn {@code amount} ngân sách của một claim đã khóa: trừ
     * budgetClaimed của Promotion (không âm), cộng releasedAmount
     * (không vượt claim) và cập nhật trạng thái. Caller phải giữ
     * khóa Promotion trước khi gọi và ghi ledger releaseRef cùng
     * transaction để retry không hoàn hai lần.
     */
    private void applyRelease(Promotion promotion, PromotionClaim claim, BigDecimal amount) {
        if (amount.signum() <= 0) {
            return;
        }
        BigDecimal remaining = claim.getDiscountAmount().subtract(releasedOf(claim));
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessException("PROMOTION_RELEASE_EXCEEDS_CLAIM", HttpStatus.CONFLICT);
        }
        BigDecimal claimed = promotion.getBudgetClaimedAmount() == null
                ? BigDecimal.ZERO : promotion.getBudgetClaimedAmount();
        promotion.setBudgetClaimedAmount(claimed.subtract(amount).max(BigDecimal.ZERO));
        claim.setReleasedAmount(releasedOf(claim).add(amount));
        claim.setStatus(statusFor(claim));
    }

    private Promotion lockPromotion(String merchantId, String promotionId) {
        return promotionRepository.lockByIdAndMerchantId(promotionId, merchantId)
                .orElseThrow(() -> new BusinessException("PROMOTION_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private PromotionClaim lockClaim(String merchantId, String claimId) {
        return claimRepository.findByIdAndMerchantIdForUpdate(claimId, merchantId)
                .orElseThrow(() -> new BusinessException("PROMOTION_CLAIM_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private static String defaultReleaseRef(String sourceType, String sourceId) {
        return "RELEASE:" + sourceType + ":" + sourceId;
    }

    /**
     * Release toàn bộ phần còn lại của một claim theo releaseRef:
     * đã có ledger (claimId, releaseRef) hoặc đã RELEASED thì no-op.
     * Thứ tự khóa cố định Promotion -> Claim chống deadlock chéo.
     * Trả true khi lần gọi này thật sự hoàn ngân sách.
     */
    private boolean releaseClaim(String merchantId, PromotionClaim observed, String releaseRef) {
        Promotion promotion = lockPromotion(merchantId, observed.getPromotionId());
        PromotionClaim claim = lockClaim(merchantId, observed.getId());
        if (releaseRepository.findByPromotionClaimIdAndReturnId(claim.getId(), releaseRef)
                .isPresent()) {
            return false;
        }
        BigDecimal remaining = claim.getDiscountAmount().subtract(releasedOf(claim));
        applyRelease(promotion, claim, remaining);
        // Ledger bất biến là khóa idempotent (claimId, releaseRef);
        // basis 1/1 vì release toàn bộ phần còn lại của claim.
        releaseRepository.save(PromotionClaimRelease.builder()
                .promotionClaimId(claim.getId()).merchantId(merchantId)
                .returnId(releaseRef).releasedAmount(remaining)
                .returnedBasis(BigDecimal.ONE).totalBasis(BigDecimal.ONE).build());
        return remaining.signum() > 0;
    }

    // --- Luồng nghiệp vụ chính ---

    @Override
    @Transactional
    public ClaimView claim(String merchantId, String promotionId, String sourceType,
                                String sourceId, BigDecimal discountAmount) {
        if (discountAmount == null || discountAmount.signum() < 0) {
            throw new BusinessException("PROMOTION_INVALID_RULE", HttpStatus.BAD_REQUEST);
        }
        var existing = claimRepository.findByPromotionIdAndSourceTypeAndSourceId(
                promotionId, sourceType, sourceId);
        if (existing.isPresent()) {
            if (!existing.get().getMerchantId().equals(merchantId)) {
                throw new BusinessException("PROMOTION_NOT_FOUND", HttpStatus.NOT_FOUND);
            }
            return view(existing.get());
        }
        Promotion promotion = lockPromotion(merchantId, promotionId);
        java.time.Instant now = java.time.Instant.now();
        if (promotion.getStatus() != PromotionStatus.PUBLISHED
                || promotion.getStartsAt() == null || promotion.getEndsAt() == null
                || now.isBefore(promotion.getStartsAt()) || !now.isBefore(promotion.getEndsAt())) {
            throw new BusinessException("PROMOTION_NOT_ACTIVE", HttpStatus.CONFLICT);
        }
        // Cập nhật ngân sách nguyên tử có điều kiện: race suất cuối
        // chỉ một transaction cộng được, còn lại 409 quota exceeded.
        int updated = promotionRepository.claimBudget(promotionId, merchantId, discountAmount);
        if (updated == 0) {
            throw new BusinessException("PROMOTION_QUOTA_EXCEEDED", HttpStatus.CONFLICT);
        }
        return view(claimRepository.save(PromotionClaim.builder()
                .promotionId(promotionId).merchantId(merchantId)
                .sourceType(sourceType).sourceId(sourceId)
                .discountAmount(discountAmount).releasedAmount(BigDecimal.ZERO)
                .status("CLAIMED").build()));
    }

    /** Bù trừ khi hủy/thanh toán thất bại/frozen hết hạn: đúng một lần. */
    @Override
    @Transactional
    public void release(String merchantId, String promotionId, String sourceType, String sourceId) {
        PromotionClaim observed = claimRepository
                .findByPromotionIdAndSourceTypeAndSourceId(promotionId, sourceType, sourceId)
                .filter(c -> c.getMerchantId().equals(merchantId))
                .orElseThrow(() -> new BusinessException("PROMOTION_CLAIM_NOT_FOUND", HttpStatus.NOT_FOUND));
        releaseClaim(merchantId, observed, defaultReleaseRef(sourceType, sourceId));
    }

    @Override
    @Transactional
    public int releaseForSource(String merchantId, String sourceType, String sourceId) {
        return releaseForSource(merchantId, sourceType, sourceId,
                defaultReleaseRef(sourceType, sourceId));
    }

    /**
     * Hoàn phần còn lại của mọi claim của một nguồn trong cùng
     * transaction hủy trước hoàn tất/thanh toán thất bại/frozen hết
     * hạn, idempotent theo (claimId, releaseRef). Claim của Chuỗi
     * Kinh Doanh khác bị bỏ qua theo bộ lọc merchantId (không lộ,
     * không chạm ngân sách tenant khác).
     */
    @Override
    @Transactional
    public int releaseForSource(String merchantId, String sourceType, String sourceId,
                                String releaseRef) {
        if (releaseRef == null || releaseRef.isBlank()) {
            throw new BusinessException("PROMOTION_RELEASE_REF_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        int released = 0;
        var claims = claimRepository.findByMerchantIdAndSourceTypeAndSourceId(
                merchantId, sourceType, sourceId).stream()
                .sorted(Comparator.comparing(PromotionClaim::getPromotionId)).toList();
        for (PromotionClaim claim : claims) {
            if (releaseClaim(merchantId, claim, releaseRef)) {
                released++;
            }
        }
        return released;
    }

    /**
     * Trả hàng sau hoàn tất không hoàn suất (Đợt 5 Mục 2.7 supersede
     * DEC-08): giữ chữ ký cho caller cũ, xác thực dữ kiện như trước
     * nhưng không chạm ngân sách/claim/ledger. Ngân sách đã chốt cho
     * đơn hoàn tất giữ nguyên kể cả khi trả một phần hay toàn bộ.
     */
    @Override
    @Transactional(readOnly = true)
    public PartialReleaseView releasePartialForSource(String merchantId, String sourceType,
                                                      String sourceId, String returnId,
                                                      BigDecimal returnedBasis,
                                                      BigDecimal totalBasis) {
        if (merchantId == null || merchantId.isBlank() || returnId == null || returnId.isBlank()
                || returnedBasis == null || totalBasis == null
                || totalBasis.signum() <= 0 || returnedBasis.signum() <= 0
                || returnedBasis.compareTo(totalBasis) > 0) {
            throw new BusinessException("PROMOTION_RELEASE_BASIS_INVALID", HttpStatus.BAD_REQUEST);
        }
        return new PartialReleaseView(returnId, BigDecimal.ZERO, false);
    }
}
