package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CAT-10: tóm tắt Category theo lô chỉ gồm Category hệ thống và Category
 * thuộc Merchant của actor. Test source, NOT RUN.
 */
class CategorySummariesScopeTest {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final ProductCategoryDependencyApi productAssignments =
            mock(ProductCategoryDependencyApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final CategoryQueryApiImpl query =
            new CategoryQueryApiImpl(categories, productAssignments, actors,
            mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));

    @Test
    void summariesExcludeOtherMerchantCategory() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_OWNER",
                MembershipDomain.MERCHANT, null, null, null, null, null, null,
                "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1"));
        List<String> ids = List.of("cat-sys", "cat-own", "cat-other");
        // Commit 2a: một query projection scope SYSTEM/owner trong SQL,
        // Category Merchant khác không xuất hiện trong kết quả.
        when(categories.findSummariesByIdsForMerchant("merchant-1", ids)).thenReturn(List.of(
                new CategorySummaryView("cat-sys", "SYS", "He thong", "ACTIVE", true, 0, null),
                new CategorySummaryView("cat-own", "FOOD", "Cua minh", "ACTIVE", false, 1, null)));

        var summaries = query.getCategorySummaries(ids);

        assertEquals(2, summaries.size());
        assertEquals("He thong", summaries.get("cat-sys").name());
        assertEquals("Cua minh", summaries.get("cat-own").name());
        assertFalse(summaries.containsKey("cat-other"));
    }
}
