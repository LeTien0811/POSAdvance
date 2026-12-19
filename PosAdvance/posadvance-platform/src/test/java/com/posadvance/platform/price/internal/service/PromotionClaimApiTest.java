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

/** DEC-08 claim/release nguyên tử, idempotent, cross-tenant che 404 (NOT_RUN). */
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
        assertThrows(BusinessException.class,
            () -> s.claim("m1", "p1", "ORDER", "o2", new BigDecimal("100001")));
        s.claim("m1", "p1", "ORDER", "o3", new BigDecimal("1000"));
        assertThrows(BusinessException.class,
            () -> s.claim("m2", "p1", "ORDER", "o3", new BigDecimal("1000")));
        assertEquals(0, s.releaseForSource("m2", "ORDER", "o3"));
    }

    @Test void partialReleaseProportionalIdempotentAndFullRemainder() {
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        // Trả 1/3: release 10000, ngân sách còn chốt 20000.
        var first = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r1",
            new BigDecimal("1"), new BigDecimal("3"));
        assertFalse(first.duplicate());
        assertEquals(0, new BigDecimal("10000").compareTo(first.releasedAmount()));
        assertEquals(0, new BigDecimal("20000").compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals("PARTIALLY_RELEASED", claims.get(0).getStatus());
        // Retry cùng returnId + cùng tỷ lệ: duplicate, không release thêm.
        var retry = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r1",
            new BigDecimal("1"), new BigDecimal("3"));
        assertTrue(retry.duplicate());
        assertEquals(0, new BigDecimal("10000").compareTo(retry.releasedAmount()));
        assertEquals(0, new BigDecimal("20000").compareTo(promotion.getBudgetClaimedAmount()));
        // Cùng returnId khác tỷ lệ: xung đột dữ kiện bất biến.
        assertThrows(BusinessException.class, () -> s.releasePartialForSource(
            "m1", "ORDER", "o1", "RETURN_ITEM:r1", new BigDecimal("2"), new BigDecimal("3")));
        // Trả toàn bộ: release đúng phần còn lại, claim RELEASED.
        var full = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r2",
            new BigDecimal("3"), new BigDecimal("3"));
        assertEquals(0, new BigDecimal("20000").compareTo(full.releasedAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals("RELEASED", claims.get(0).getStatus());
        assertEquals(0, new BigDecimal("30000").compareTo(claims.get(0).getReleasedAmount()));
    }

    @Test void partialReleaseRoundingNeverExceedsClaimAndRegressedBasisRejected() {
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("100"));
        // 100/3 làm tròn 33.33 từng bước tích lũy, không vượt 100.
        s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r1",
            BigDecimal.ONE, new BigDecimal("3"));
        var second = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r2",
            new BigDecimal("2"), new BigDecimal("3"));
        assertEquals(0, new BigDecimal("33.34").compareTo(second.releasedAmount()));
        // Tỷ lệ đi lùi so với đã release bị từ chối.
        assertThrows(BusinessException.class, () -> s.releasePartialForSource(
            "m1", "ORDER", "o1", "RETURN_ITEM:r3", BigDecimal.ONE, new BigDecimal("3")));
        var full = s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r4",
            new BigDecimal("3"), new BigDecimal("3"));
        assertEquals(0, new BigDecimal("33.33").compareTo(full.releasedAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
        // Không claim: no-op; tỷ lệ không hợp lệ: từ chối.
        assertEquals(0, BigDecimal.ZERO.compareTo(s.releasePartialForSource(
            "m1", "ORDER", "no-claim", "RETURN_ITEM:r9", BigDecimal.ONE, BigDecimal.ONE)
            .releasedAmount()));
        assertThrows(BusinessException.class, () -> s.releasePartialForSource(
            "m1", "ORDER", "o1", "RETURN_ITEM:r10", new BigDecimal("4"), new BigDecimal("3")));
    }

    @Test void releaseForSourceAfterPartialReleasesOnlyRemainder() {
        var s = svc();
        s.claim("m1", "p1", "ORDER", "o1", new BigDecimal("30000"));
        s.releasePartialForSource("m1", "ORDER", "o1", "RETURN_ITEM:r1",
            BigDecimal.ONE, new BigDecimal("3"));
        assertEquals(1, s.releaseForSource("m1", "ORDER", "o1"));
        assertEquals(0, BigDecimal.ZERO.compareTo(promotion.getBudgetClaimedAmount()));
        assertEquals(0, s.releaseForSource("m1", "ORDER", "o1"));
    }
}
