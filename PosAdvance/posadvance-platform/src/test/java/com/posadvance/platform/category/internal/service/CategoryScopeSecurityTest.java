package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CAT F1 regression lock: cross-tenant category access must not leak or
 * mutate. Test source only, NOT RUN (execution requires Owner approval).
 */
class CategoryScopeSecurityTest {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final MerchantCategoryRepository assignments = mock(MerchantCategoryRepository.class);
    private final ProductCategoryDependencyApi productAssignments = mock(ProductCategoryDependencyApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final CategoryQueryApiImpl query = new CategoryQueryApiImpl(categories, productAssignments,
            actors, mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));
    private final ProductCategoryDependencyApi productCategoryApi = mock(ProductCategoryDependencyApi.class);

    private final CategoryWriteApiWriteImpl write = new CategoryWriteApiWriteImpl(
            categories,
            actors,
            productCategoryApi,
            mock(CategoryAuditWriter.class), mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));

    private CurrentActorContext actor(String merchantId) {
        return new CurrentActorContext("MERCHANT", "subject-1", "member-1", merchantId,
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    private Category merchantCategory() {
        // Commit 1 Category đợt 1: ownership ở owner_merchant_id (merchant-2),
        // actor merchant-1 là tenant khác.
        return Category.builder().categoryId("cat-1").code("FOOD").name("Food")
                .status("ACTIVE").initialCategory(false).ownerMerchantId("merchant-2").build();
    }

    @Test
    void detailOfOtherMerchantCategoryLooksNotFound() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        when(categories.findByCategoryId("cat-1")).thenReturn(Optional.of(merchantCategory()));
        BusinessException ex = assertThrows(BusinessException.class, () -> query.detail("cat-1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void validateCategoryAccessRequiresRealOwner() {
        when(categories.findByCategoryId("cat-1")).thenReturn(Optional.of(merchantCategory()));
        assertThrows(BusinessException.class,
                () -> query.validateCategoryAccess("cat-1", "merchant-1"));
        // Đúng owner thì qua.
        query.validateCategoryAccess("cat-1", "merchant-2");
    }

    @Test
    void systemDirectoryRejectsMerchantActor() {
        // Commit 3/7 (2b): danh sách SYSTEM chuyển sang SystemCategoryApi,
        // actor Customer bị chặn 403 kể cả khi có quyền Category Merchant.
        var systemCategories = new SystemCategoryApiImpl(
                categories, actors, productCategoryApi, mock(CategoryAuditWriter.class));
        when(actors.current()).thenReturn(actor("merchant-1"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> systemCategories.search(null, null,
                        org.springframework.data.domain.PageRequest.of(0, 10)));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void updateOtherMerchantCategoryLooksNotFound() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        when(categories.findByCategoryIdForUpdate("cat-1")).thenReturn(Optional.of(merchantCategory()));
        var request = new ManagerCategoryMerchantRequest(null, null, "New name", null, null, null, 0L);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> write.updateCategory(request, "cat-1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void createWithSystemPrefixOrUnknownStatusIsBadField() {
        when(actors.current()).thenReturn(actor("merchant-1"));
        var sysCode = new ManagerCategoryMerchantRequest("SYS_FOOD", null, "Food", null, null, null);
        assertThrows(BusinessException.class, () -> write.createCategory(sysCode));
        var badStatus = new ManagerCategoryMerchantRequest("FOOD", null, "Food", "ARCHIVED", null, null);
        assertThrows(BusinessException.class, () -> write.createCategory(badStatus));
    }

    @Test
    void merchantAssignmentReadForOtherMerchantIsDenied() {
        var assignmentQuery = new MerchantCategoryAssignmentQueryApiImpl(assignments, actors, mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));
        when(actors.current()).thenReturn(actor("merchant-1"));
        assertThrows(BusinessException.class, () -> assignmentQuery.getByMerchant("merchant-2"));
        when(assignments.findByMerchantId("merchant-1")).thenReturn(List.of());
        assertEquals(List.of(), assignmentQuery.getByMerchant("merchant-1"));
    }
}
