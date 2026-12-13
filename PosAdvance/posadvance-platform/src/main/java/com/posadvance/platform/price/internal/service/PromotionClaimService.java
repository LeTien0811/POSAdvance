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
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;

/**
 * Chốt ngân sách khuyến mãi nguyên tử (DEC-08): khóa hàng Promotion,
 * kiểm tra hiệu lực [startsAt, endsAt) và ngân sách còn lại, ghi claim
 * duy nhất theo (promotion, sourceType, sourceId) để retry không trừ hai
 * lần. Hoàn trả dùng release/releasePartialForSource để bù trừ đúng một
 * lần cho mỗi return, không release vượt discountAmount của claim.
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
     * Hoàn {@code amount} ngân sách của một claim đã khóa: trừ budgetClaimed
     * của Promotion (không âm), cộng releasedAmount (không vượt claim) và
     * cập nhật trạng thái. Caller phải giữ khóa Promotion trước khi gọi.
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
        LocalDateTime now = LocalDateTime.now();
        if (promotion.getStatus() != PromotionStatus.PUBLISHED
                || now.isBefore(promotion.getStartsAt()) || !now.isBefore(promotion.getEndsAt())) {
            throw new BusinessException("PROMOTION_NOT_ACTIVE", HttpStatus.CONFLICT);
        }
        BigDecimal claimed = promotion.getBudgetClaimedAmount() == null
                ? BigDecimal.ZERO : promotion.getBudgetClaimedAmount();
        if (promotion.getBudgetAmount() != null
                && claimed.add(discountAmount).compareTo(promotion.getBudgetAmount()) > 0) {
            throw new BusinessException("PROMOTION_BUDGET_EXCEEDED", HttpStatus.CONFLICT);
        }
        promotion.setBudgetClaimedAmount(claimed.add(discountAmount));
        return view(claimRepository.save(PromotionClaim.builder()
                .promotionId(promotionId).merchantId(merchantId)
                .sourceType(sourceType).sourceId(sourceId)
                .discountAmount(discountAmount).releasedAmount(BigDecimal.ZERO)
                .status("CLAIMED").build()));
    }

    /** Bù trừ khi hủy/trả toàn bộ: chỉ hoàn phần còn lại, đúng một lần. */
    @Override
    @Transactional
    public void release(String merchantId, String promotionId, String sourceType, String sourceId) {
        PromotionClaim observed = claimRepository
                .findByPromotionIdAndSourceTypeAndSourceId(promotionId, sourceType, sourceId)
                .filter(c -> c.getMerchantId().equals(merchantId))
                .orElseThrow(() -> new BusinessException("PROMOTION_CLAIM_NOT_FOUND", HttpStatus.NOT_FOUND));
        if ("RELEASED".equals(observed.getStatus())) {
            return;
        }
        // Thứ tự khóa cố định Promotion -> Claim như releasePartialForSource.
        Promotion promotion = lockPromotion(merchantId, promotionId);
        PromotionClaim claim = lockClaim(merchantId, observed.getId());
        applyRelease(promotion, claim,
                claim.getDiscountAmount().subtract(releasedOf(claim)));
    }

    /**
     * Hoàn phần còn lại của mọi claim của một nguồn trong cùng transaction
     * hủy/trả toàn bộ, kể cả claim đã release một phần. Claim của Merchant
     * khác bị bỏ qua theo bộ lọc merchantId (không lộ, không chạm ngân sách
     * tenant khác); đã RELEASED thì không trừ lại.
     */
    @Override
    @Transactional
    public int releaseForSource(String merchantId, String sourceType, String sourceId) {
        int released = 0;
        var claims = claimRepository.findByMerchantIdAndSourceTypeAndSourceId(
                merchantId, sourceType, sourceId).stream()
                .sorted(Comparator.comparing(PromotionClaim::getPromotionId)).toList();
        for (PromotionClaim claim : claims) {
            if ("RELEASED".equals(claim.getStatus())) {
                continue;
            }
            release(merchantId, claim.getPromotionId(), sourceType, sourceId);
            released++;
        }
        return released;
    }

    /**
     * Release tỷ lệ tích lũy khi trả một phần (xem contract ở PromotionClaimApi).
     * Mỗi claim: mục tiêu = discount × returnedBasis/totalBasis; chỉ release
     * phần chênh, ghi ledger bất biến theo returnId. Trả toàn bộ
     * (returnedBasis = totalBasis) release đúng phần còn lại.
     */
    @Override
    @Transactional
    public PartialReleaseView releasePartialForSource(String merchantId, String sourceType,
                                                      String sourceId, String returnId,
                                                      BigDecimal returnedBasis, BigDecimal totalBasis) {
        if (merchantId == null || merchantId.isBlank() || returnId == null || returnId.isBlank()
                || returnedBasis == null || totalBasis == null
                || totalBasis.signum() <= 0 || returnedBasis.signum() <= 0
                || returnedBasis.compareTo(totalBasis) > 0) {
            throw new BusinessException("PROMOTION_RELEASE_BASIS_INVALID", HttpStatus.BAD_REQUEST);
        }
        var claims = claimRepository.findByMerchantIdAndSourceTypeAndSourceId(
                merchantId, sourceType, sourceId).stream()
                .sorted(Comparator.comparing(PromotionClaim::getPromotionId)).toList();
        if (claims.isEmpty()) {
            return new PartialReleaseView(returnId, BigDecimal.ZERO, false);
        }
        BigDecimal releasedThisReturn = BigDecimal.ZERO;
        boolean duplicate = true;
        for (PromotionClaim observed : claims) {
            // Thứ tự khóa cố định Promotion -> Claim để tránh deadlock chéo.
            Promotion promotion = lockPromotion(merchantId, observed.getPromotionId());
            PromotionClaim claim = lockClaim(merchantId, observed.getId());
            var prior = releaseRepository.findByPromotionClaimIdAndReturnId(claim.getId(), returnId);
            if (prior.isPresent()) {
                // Retry cùng return: dữ kiện tỷ lệ phải khớp dòng ledger gốc.
                if (prior.get().getReturnedBasis().compareTo(returnedBasis) != 0
                        || prior.get().getTotalBasis().compareTo(totalBasis) != 0) {
                    throw new BusinessException("PROMOTION_RELEASE_RETURN_CONFLICT", HttpStatus.CONFLICT);
                }
                releasedThisReturn = releasedThisReturn.add(prior.get().getReleasedAmount());
                continue;
            }
            duplicate = false;
            BigDecimal target = claim.getDiscountAmount().multiply(returnedBasis)
                    .divide(totalBasis, 2, RoundingMode.HALF_UP)
                    .min(claim.getDiscountAmount());
            BigDecimal delta = target.subtract(releasedOf(claim));
            if (delta.signum() < 0) {
                // Tỷ lệ tích lũy đi lùi so với đã release: dữ liệu return mâu
                // thuẫn, không thu hồi ngân sách đã hoàn.
                throw new BusinessException("PROMOTION_RELEASE_BASIS_REGRESSED", HttpStatus.CONFLICT);
            }
            applyRelease(promotion, claim, delta);
            releaseRepository.save(PromotionClaimRelease.builder()
                    .promotionClaimId(claim.getId()).merchantId(merchantId)
                    .returnId(returnId).releasedAmount(delta)
                    .returnedBasis(returnedBasis).totalBasis(totalBasis).build());
            releasedThisReturn = releasedThisReturn.add(delta);
        }
        return new PartialReleaseView(returnId, releasedThisReturn, duplicate);
    }
}
