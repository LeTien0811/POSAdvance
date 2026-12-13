package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.entity.MerchantCategoryAssignment;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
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
    private final MerchantCategoryRepository assignments = mock(MerchantCategoryRepository.class);
    private final ProductCategoryAssignmentQueryApi productAssignments =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final CategoryQueryApiImpl query =
            new CategoryQueryApiImpl(categories, assignments, productAssignments, actors);

    @Test
    void summariesExcludeOtherMerchantCategory() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_OWNER",
                MembershipDomain.MERCHANT, null, null, null, null, null, null,
                "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1"));
        List<String> ids = List.of("cat-sys", "cat-own", "cat-other");
        when(categories.findAllById(ids)).thenReturn(List.of(
                Category.builder().categoryId("cat-sys").name("He thong")
                        .initialCategory(true).build(),
                Category.builder().categoryId("cat-own").name("Cua minh")
                        .initialCategory(false).build(),
                Category.builder().categoryId("cat-other").name("Cua nguoi khac")
                        .initialCategory(false).build()));
        when(assignments.findByCategoryIdIn(ids)).thenReturn(List.of(
                MerchantCategoryAssignment.builder()
                        .merchantId("merchant-1").categoryId("cat-own").build(),
                MerchantCategoryAssignment.builder()
                        .merchantId("merchant-2").categoryId("cat-other").build()));

        var summaries = query.getCategorySummaries(ids);

        assertEquals(2, summaries.size());
        assertEquals("He thong", summaries.get("cat-sys").name());
        assertEquals("Cua minh", summaries.get("cat-own").name());
        assertFalse(summaries.containsKey("cat-other"));
    }
}
