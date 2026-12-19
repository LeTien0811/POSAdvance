package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionClaim;
import com.posadvance.platform.price.internal.entity.PromotionClaimRelease;
import com.posadvance.platform.price.internal.repository.PromotionClaimReleaseRepository;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionClaimRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Đợt 5 Commit 2a claim/release nguyên tử, idempotent, trả hàng không hoàn suất (NOT_RUN). */
class PromotionClaimApiTest {
    private final List<PromotionClaim> claims = new ArrayList<>();
    private final List<PromotionClaimRelease> releases = new ArrayList<>();
    private final Promotion promotion = new Promotion();

    private PromotionClaimService svc() {
        promotion.setStatus(PromotionStatus.PUBLISHED);
        promotion.setStartsAt(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS));
        promotion.setEndsAt(java.time.Instant.now().plus(1, java.time.temporal.ChronoUnit.DAYS));
        promotion.setBudgetAmount(new BigDecimal("100000"));
        promotion.setBudgetClaimedAmount(BigDecimal.ZERO);
        var promotions = mock(PromotionRepository.class);
        when(promotions.lockByIdAndMerchantId("p1", "m1")).thenReturn(Optional.of(promotion));
        // Cập nhật ngân sách có điều kiện nguyên tử: mô phỏng WHERE
        // budgetClaimed + amount <= budgetAmount của repository thật.
        when(promotions.claimBudget(anyString(), anyString(), any())).thenAnswer(i -> {
            BigDecimal amount = i.getArgument(2);
            BigDecimal claimed = promotion.getBudgetClaimedAmount() == null
                    ? BigDecimal.ZERO : promotion.getBudgetClaimedAmount();
            if (promotion.getBudgetAmount() != null
                    && claimed.add(amount).compareTo(promotion.getBudgetAmount()) > 0) return 0;
            promotion.setBudgetClaimedAmount(claimed.add(amount));
            return 1;
        });
        var repo = mock(PromotionClaimRepository.class);
        when(repo.save(any())).thenAnswer(i -> { PromotionClaim c = i.getArgument(0); if (c.getId() == null) c.setId("claim-" + (claims.size() + 1)); claims.add(c); return c; });
        when(repo.findByIdAndMerchantIdForUpdate(anyString(), anyString()))
            .thenAnswer(i -> claims.stream().filter(c -> c.getId().equals(i.getArgument(0))
                && c.getMerchantId().equals(i.getArgument(1))).findFirst());
        var releaseRepo = mock(PromotionClaimReleaseRepository.class);
        when(releaseRepo.save(any())).thenAnswer(i -> { releases.add(i.getArgument(0)); return i.getArgument(0); });
        when(releaseRepo.findByPromotionClaimIdAndReturnId(anyString(), anyString()))
            .thenAnswer(i -> releases.stream().filter(r -> r.getPromotionClaimId().equals(i.getArgument(0))
                && r.getReturnId().equals(i.getArgument(1))).findFirst());
        when(repo.findByPromotionIdAndSourceTypeAndSourceId(anyString(), anyString(), anyString()))
            .thenAnswer(i -> claims.stream().filter(c -> c.getPromotionId().equals(i.getArgument(0))
                && c.getSourceType().equals(i.getArgument(1)) && c.getSourceId().equals(i.getArgument(2))).findFirst());
        when(repo.findByMerchantIdAndSourceTypeAndSourceId(anyString(), anyString(), anyString()))
            .thenAnswer(i -> claims.stream().filter(c -> c.getMerchantId().equals(i.getArgument(0))
                && c.getSourceType().equals(i.getArgument(1)) && c.getSourceId().equals(i.getArgument(2))).toList());
        return new PromotionClaimService(promotions, repo, releaseRepo);
    }

    @Test void claimIdempotentAndReleaseForSourceOnce() {
        var s = svc();
        var first = s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        var retry = s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        assertEquals("CLAIMED", first.status());
        assertEquals(first.discountAmount(), retry.discountAmount());
        assertEquals(0, new BigDecimal("30000").compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals(1, s.releaseForSource("m1", "ORDER", "o1"));
        assertEquals(0, s.releaseForSource("m1", "ORDER", "o1"));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
    }

    @Test void budgetExceededAndCrossTenantDenied() {
        var s = svc();
        var quota = assertThrows(BusinessException.class,
            () -> s.claim("m1", "p1", "ORDER", "o2", new BigDecimal("100001")));
        assertTrue(quota.getMessage().contains("PROMOTION_QUOTA_EXCEEDED"));
        s.claim("m1", "p1", "ORDER", "o3", new BigDecimal("1000"));
        assertThrows(BusinessException.class,
            () -> s.claim("m2", "p1", "ORDER", "o3", new BigDecimal("1000")));
        assertEquals(0, s.releaseForSource("m2", "ORDER", "o3"));
    }

    @Test void returnAfterCompletionDoesNotRestoreBudget() {
        // Đợt 5 Mục 2.7 supersede DEC-08: trả một phần hay toàn bộ
        // sau hoàn tất đều không hoàn suất/ngân sách, không ghi ledger.
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        var partial = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r1",
            new BigDecimal("1"), new BigDecimal("3"));
        assertEquals(0, BigDecimal.ZERO.compareTo(partial.releasedAmount()));
        var full = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r2",
            new BigDecimal("3"), new BigDecimal("3"));
        assertEquals(0, BigDecimal.ZERO.compareTo(full.releasedAmount()));
        assertEquals(0, new BigDecimal("30000").compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals("CLAIMED", claims.get(0).getStatus());
        assertTrue(releases.isEmpty());
        // Dữ kiện tỷ lệ không hợp lệ vẫn bị từ chối rõ.
        assertThrows(BusinessException.class, () -> s.releasePartialForSource(
            "m1", "ORDER", "o1", "RETURN_ITEM:r3", new BigDecimal("4"), new BigDecimal("3")));
    }

    @Test void releaseForSourceWithReleaseRefIsIdempotentOnce() {
        // Hủy trước hoàn tất: releaseRef cố định chỉ hoàn một lần,
        // retry cùng releaseRef là no-op qua ledger (claimId, releaseRef).
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        assertEquals(1, s.releaseForSource("m1", "ORDER", "o1", "ORDER_CANCEL:o1"));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals(0, s.releaseForSource("m1", "ORDER", "o1", "ORDER_CANCEL:o1"));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals(1, releases.size());
        assertEquals("ORDER_CANCEL:o1", releases.get(0).getReturnId());
    }

    @Test void claimRaceForLastBudgetOnlyOneWins() {
        // Logic race suất cuối ở mức unit: ngân sách 100000, claim
        // đầu 60000 thắng, claim sau 50000 vượt ngân sách còn lại
        // nên 409 PROMOTION_QUOTA_EXCEEDED, không chốt vượt trần.
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("60000"));
        var quota = assertThrows(BusinessException.class,
            () -> s.claim("m1", "p1", "ORDER", "o2", new BigDecimal("50000")));
        assertTrue(quota.getMessage().contains("PROMOTION_QUOTA_EXCEEDED"));
        assertEquals(0, new BigDecimal("60000").compareTo(promotion.getBudgetClaimedAmount()));
        // Vừa đúng ngân sách còn lại thì thắng.
        s.claim("m1", "p1", "ORDER", "o3", new BigDecimal("40000"));
        assertEquals(0, new BigDecimal("100000").compareTo(promotion.getBudgetClaimedAmount()));
    }
}
