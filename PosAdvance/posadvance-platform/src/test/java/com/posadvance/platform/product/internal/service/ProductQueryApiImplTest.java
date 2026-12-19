package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Focused contract tests for LOCAL-PRD-01. Written only; NOT RUN in this task
 * (build/test requires Project Owner approval).
 */
class ProductQueryApiImplTest {

    private final ProductRepository repository = mock(ProductRepository.class);
    private final MerchantProductAssignmentRepository assignments =
            mock(MerchantProductAssignmentRepository.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final ProductQueryApiImpl service =
            new ProductQueryApiImpl(repository, assignments, actors);

    private CurrentActorContext actor(String merchantId) {
        return new CurrentActorContext("MERCHANT", "subject-1", "member-1", merchantId,
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    private record CapturedSearch(Pageable pageable, String sortField, String sortDirection) {
    }

    private CapturedSearch captureSearch(String keyword, String status, Pageable pageable,
                                   ArgumentCaptor<String> keywordCaptor,
                                   ArgumentCaptor<String> statusCaptor) {
        when(actors.current()).thenReturn(actor("merchant-1"));
        when(repository.searchProductsForMerchant(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        service.search(keyword, status, pageable);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        ArgumentCaptor<String> merchantCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> sortFieldCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> sortDirectionCaptor = ArgumentCaptor.forClass(String.class);
        verify(repository).searchProductsForMerchant(merchantCaptor.capture(), any(),
                keywordCaptor.capture(), statusCaptor.capture(),
                sortFieldCaptor.capture(), sortDirectionCaptor.capture(),
                pageableCaptor.capture());
        assertEquals("merchant-1", merchantCaptor.getValue());
        return new CapturedSearch(pageableCaptor.getValue(),
                sortFieldCaptor.getValue(), sortDirectionCaptor.getValue());
    }

    @Test
    void blankKeywordAndStatusBecomeNullFilters() {
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        captureSearch("   ", null, PageRequest.of(0, 20), keyword, status);
        assertNull(keyword.getValue());
        assertNull(status.getValue());
    }

    @Test
    void keywordIsTrimmedLowercasedAndLikeWildcardsEscaped() {
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        captureSearch("  50%_OFF\\ ", " active ", PageRequest.of(0, 20), keyword, status);
        assertEquals("50\\%\\_off\\\\", keyword.getValue());
        assertEquals("ACTIVE", status.getValue());
    }

    @Test
    void unknownStatusIsRejectedAsBadField() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.search(null, "not-a-status", PageRequest.of(0, 20)));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void searchWithoutMerchantActorIsDenied() {
        when(actors.current()).thenReturn(actor(null));
        assertThrows(BusinessException.class,
                () -> service.search(null, null, PageRequest.of(0, 20)));
    }

    @Test
    void invalidSortPropertyIsRejectedAsBadField() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        assertThrows(BusinessException.class, () -> service.search(null, null,
                PageRequest.of(0, 20, Sort.by("merchantId"))));
    }

    @Test
    void detailOfOtherMerchantProductLooksNotFound() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        Product other = Product.builder().productId("p-2").name("Other").status("ACTIVE").build();
        when(repository.findByProductId("p-2")).thenReturn(java.util.Optional.of(other));
        when(assignments.existsByMerchantIdAndProductId("merchant-1", "p-2")).thenReturn(false);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.detail("p-2"));
        assertEquals(org.springframework.http.HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void unsortedPageableGetsDeterministicDefaultSortAndSizeCap() {
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        CapturedSearch captured = captureSearch(null, null, PageRequest.of(2, 500), keyword, status);
        assertEquals(2, captured.pageable().getPageNumber());
        assertEquals(100, captured.pageable().getPageSize());
        // Sort tường minh cho native SQL (tie-break p.product_id trong
        // SQL); Pageable không còn Sort để tránh p.productId (UAT 500).
        assertEquals("name", captured.sortField());
        assertEquals("ASC", captured.sortDirection());
        assertTrue(captured.pageable().getSort().isUnsorted());
    }

    @Test
    void callerSortIsKeptAsExplicitNativeSort() {
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        CapturedSearch captured = captureSearch(null, null,
                PageRequest.of(0, 20, Sort.by("createdAt").descending()), keyword, status);
        assertEquals("createdAt", captured.sortField());
        assertEquals("DESC", captured.sortDirection());
        assertTrue(captured.pageable().getSort().isUnsorted());
    }

    @Test
    void nullPageableFallsBackToFirstPage() {
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        CapturedSearch captured = captureSearch(null, null, null, keyword, status);
        assertEquals(0, captured.pageable().getPageNumber());
        assertEquals(20, captured.pageable().getPageSize());
        assertEquals("name", captured.sortField());
        assertEquals("ASC", captured.sortDirection());
    }
}
