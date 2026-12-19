package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PRD F2 regression lock: searchProductsForPricing must filter by the real
 * Merchant ownership link and honor categoryId/scope. Test source only,
 * NOT RUN (execution requires Project Owner approval).
 */
class MerchantProductQueryApiImplTest {

    private final ProductRepository products = mock(ProductRepository.class);
    private final MerchantProductAssignmentRepository assignments =
            mock(MerchantProductAssignmentRepository.class);
    private final CategoryQueryApi categories = mock(CategoryQueryApi.class);
    private final ProductCategoryAssignmentQueryApi productCategories =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MerchantProductQueryApiImpl service =
            new MerchantProductQueryApiImpl(products, assignments, categories, productCategories, actors);

    private CurrentActorContext actor(String merchantId) {
        return new CurrentActorContext("MERCHANT", "subject-1", "member-1", merchantId,
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    @Test
    void pricingSearchFiltersByMerchantAndCategoryWithEscapedKeyword() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        when(products.searchProductsForMerchant(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.searchProductsForPricing("merchant-1", "store-1", "STORE_SPECIFIC",
                "cat-1", " active ", "50%_off", PageRequest.of(0, 500));

        verify(categories).validateCategoryAccess("cat-1", "merchant-1");
        ArgumentCaptor<String> keyword = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        ArgumentCaptor<String> sortField = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> sortDirection = ArgumentCaptor.forClass(String.class);
        verify(products).searchProductsForMerchant(eq("merchant-1"), eq("cat-1"),
                keyword.capture(), status.capture(),
                sortField.capture(), sortDirection.capture(), pageable.capture());
        assertEquals("50\\%\\_off", keyword.getValue());
        assertEquals("ACTIVE", status.getValue());
        assertEquals(100, pageable.getValue().getPageSize());
        // Native query: sort tách thành tham số tường minh cho SQL map
        // sang cột thật, Pageable không còn Sort để Spring Data không
        // append p.productId vào ORDER BY (UAT ma trận giá 500).
        assertEquals("name", sortField.getValue());
        assertEquals("ASC", sortDirection.getValue());
        assertTrue(pageable.getValue().getSort().isUnsorted());
    }

    @Test
    void summaryUsesUnifiedDtoWithRealCategoryAndTrackingFlag() {
        Product product = Product.builder().productId("prod-1").name("Ca phe")
                .baseUomCode("LY").status("active").build();
        MerchantProductAssignment assignment = MerchantProductAssignment.builder()
                .merchantId("merchant-1").productId("prod-1").trackInventory(true).sku("SKU-1").build();
        when(products.findByProductId("prod-1")).thenReturn(Optional.of(product));
        when(assignments.findByProductIdIn(List.of("prod-1"))).thenReturn(List.of(assignment));
        when(productCategories.getByProductIds(List.of("prod-1"))).thenReturn(List.of(
                new ProductCategoryDto("pca-1", "cat-1", "prod-1", null, null, null, null)));

        var summary = service.getProductSummary("merchant-1", "prod-1");

        assertTrue(summary.isPresent());
        assertEquals("merchant-1", summary.get().merchantId());
        assertEquals("cat-1", summary.get().categoryId());
        assertEquals(Boolean.TRUE, summary.get().trackInventory());
        assertEquals("ACTIVE", summary.get().status());
    }

    @Test
    void summaryOfOtherMerchantProductIsEmpty() {
        Product product = Product.builder().productId("prod-1").name("Ca phe")
                .baseUomCode("LY").status("ACTIVE").build();
        when(products.findByProductId("prod-1")).thenReturn(Optional.of(product));
        when(assignments.findByProductIdIn(List.of("prod-1"))).thenReturn(List.of(
                MerchantProductAssignment.builder().merchantId("merchant-2")
                        .productId("prod-1").trackInventory(true).build()));
        when(productCategories.getByProductIds(List.of("prod-1"))).thenReturn(List.of(
                new ProductCategoryDto("pca-1", "cat-1", "prod-1", null, null, null, null)));

        assertTrue(service.getProductSummary("merchant-1", "prod-1").isEmpty());
    }

    @Test
    void pricingSearchForOtherMerchantIsDenied() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        assertThrows(BusinessException.class, () -> service.searchProductsForPricing(
                "merchant-2", null, null, null, null, null, PageRequest.of(0, 20)));
    }

    @Test
    void storeScopeWithoutStoreIdIsBadField() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        assertThrows(BusinessException.class, () -> service.searchProductsForPricing(
                "merchant-1", null, "STORE_SPECIFIC", null, null, null, PageRequest.of(0, 20)));
    }

    @Test
    void unknownScopeAndStatusAreBadField() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        assertThrows(BusinessException.class, () -> service.searchProductsForPricing(
                "merchant-1", null, "EVERYTHING", null, null, null, PageRequest.of(0, 20)));
        assertThrows(BusinessException.class, () -> service.searchProductsForPricing(
                "merchant-1", null, null, null, "ALL", null, PageRequest.of(0, 20)));
    }
}
