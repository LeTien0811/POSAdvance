package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.product.internal.service.ProductCategoryDependencyApiImpl;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Commit 2a/7 Category đợt 1: Query/Dependency APIs trên assignment
 * canonical. Guard rỗng không bắn SQL, lockAndValidateSelectableCategory
 * qua FOR SHARE repository, reassignSelectedProducts rỗng trả 0,
 * preview tách active/inactive/total. Test source phía Muse NOT_RUN;
 * Owner chạy local theo báo cáo Commit 2a. Concurrency FOR SHARE vs
 * FOR UPDATE và đếm/chuyển thật cần PostgreSQL UAT mục 7 kế hoạch.
 */
class CategoryDependencyCommit2aTest {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final ProductCategoryDependencyApi dependencies =
            mock(ProductCategoryDependencyApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final CategoryQueryApiImpl query =
            new CategoryQueryApiImpl(categories, dependencies, actors,
            mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));

    @Test
    void findSummariesByIdsEmptyGuardNeverQueries() {
        assertEquals(Map.of(), query.findSummariesByIds(null));
        assertEquals(Map.of(), query.findSummariesByIds(List.of()));
        assertEquals(Map.of(), query.findSummariesByIds(List.of(" ", "")));
        verifyNoInteractions(categories, actors);
    }

    @Test
    void lockAndValidateSelectableRejectsOtherMerchantInactiveAndNonSystem() {
        Category own = Category.builder().categoryId("cat-1").code("FOOD").name("Food")
                .status("ACTIVE").initialCategory(false)
                .ownerMerchantId("merchant-1").build();
        when(categories.findByCategoryIdForShare("cat-1")).thenReturn(Optional.of(own));

        BusinessException other = assertThrows(BusinessException.class,
                () -> query.lockAndValidateSelectableCategory("merchant-2", "cat-1", false));
        assertEquals("CATEGORY_NOT_FOUND", other.getMessage());

        BusinessException nonSystem = assertThrows(BusinessException.class,
                () -> query.lockAndValidateSelectableCategory("merchant-1", "cat-1", true));
        assertEquals("CATEGORY_NOT_SYSTEM", nonSystem.getMessage());

        own.setStatus("INACTIVE");
        BusinessException inactive = assertThrows(BusinessException.class,
                () -> query.lockAndValidateSelectableCategory("merchant-1", "cat-1", false));
        assertEquals("CATEGORY_INACTIVE", inactive.getMessage());

        own.setStatus("ACTIVE");
        query.lockAndValidateSelectableCategory("merchant-1", "cat-1", false);
    }

    @Test
    void reassignSelectedEmptyReturnsZeroWithoutSql() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var api = new ProductCategoryDependencyApiImpl(jdbc);

        assertEquals(0, api.reassignSelectedProducts("merchant-1", "cat-1", "cat-2", null));
        assertEquals(0, api.reassignSelectedProducts("merchant-1", "cat-1", "cat-2", List.of()));
        assertEquals(Map.of(), api.countProductsByCategoryIdsForMerchant("merchant-1", List.of()));
        assertEquals(Map.of(), api.countProductsByCategoryIdsForMerchant("merchant-1", null));
        verifyNoInteractions(jdbc);
    }

    @Test
    void replacementPreviewSplitsActiveInactiveTotal() {
        var preview = CategoryReplacementPreview.of("cat-1", 3L, 2L);
        assertEquals(3L, preview.activeCount());
        assertEquals(2L, preview.inactiveCount());
        assertEquals(5L, preview.totalCount());
        assertEquals(5L, preview.affectedProductCount());
    }
}
