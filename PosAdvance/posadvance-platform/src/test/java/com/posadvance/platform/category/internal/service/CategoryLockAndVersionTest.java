package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.MerchantProductCategoryApi;

/**
 * Khôi phục lockActiveCategory (interface + caller gán sản phẩm còn gọi,
 * impl từng bị mất do stale-base) và expectedVersion end-to-end.
 */
class CategoryLockAndVersionTest {

    private final CategoryRepository categoryRepository = mock(CategoryRepository.class);
    private final MerchantCategoryRepository assignmentRepository = mock(MerchantCategoryRepository.class);
    private final CurrentActorContextProvider actorProvider = mock(CurrentActorContextProvider.class);
    private final CategoryWriteApiWriteImpl service = new CategoryWriteApiWriteImpl(
            categoryRepository, assignmentRepository, actorProvider,
            mock(MerchantProductCategoryApi.class));

    private Category category(String status, boolean initial, long version) {
        return Category.builder()
                .categoryId("cat-1")
                .code("CAT1")
                .name("Danh mục")
                .status(status)
                .initialCategory(initial)
                .version(version)
                .build();
    }

    @Test
    void lockActiveCategoryRejectsInactive() {
        when(categoryRepository.findByCategoryIdForUpdate("cat-1"))
                .thenReturn(Optional.of(category("INACTIVE", false, 1L)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.lockActiveCategory("merchant-1", "cat-1"));
        assertEquals("CATEGORY_INACTIVE", ex.getMessage());
    }

    @Test
    void lockActiveCategoryRejectsOtherMerchantWithoutLeaking() {
        when(categoryRepository.findByCategoryIdForUpdate("cat-1"))
                .thenReturn(Optional.of(category("ACTIVE", false, 1L)));
        when(assignmentRepository.existsByMerchantIdAndCategoryId("merchant-2", "cat-1"))
                .thenReturn(false);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.lockActiveCategory("merchant-2", "cat-1"));
        assertEquals("CATEGORY_NOT_FOUND", ex.getMessage());
    }

    @Test
    void lockActiveCategoryAcceptsOwnedActiveAndSystemInitial() {
        when(categoryRepository.findByCategoryIdForUpdate("cat-1"))
                .thenReturn(Optional.of(category("ACTIVE", false, 1L)));
        when(assignmentRepository.existsByMerchantIdAndCategoryId("merchant-1", "cat-1"))
                .thenReturn(true);
        service.lockActiveCategory("merchant-1", "cat-1");

        when(categoryRepository.findByCategoryIdForUpdate("cat-1"))
                .thenReturn(Optional.of(category("ACTIVE", true, 1L)));
        service.lockActiveCategory("merchant-1", "cat-1");
    }

    @Test
    void updateCategoryRejectsStaleExpectedVersion() {
        when(actorProvider.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "membership-1", "merchant-1", "MERCHANT_OWNER"));
        when(categoryRepository.findByCategoryIdForUpdate("cat-1"))
                .thenReturn(Optional.of(category("ACTIVE", false, 3L)));
        when(assignmentRepository.existsByMerchantIdAndCategoryId("merchant-1", "cat-1"))
                .thenReturn(true);
        ManagerCategoryMerchantRequest request = new ManagerCategoryMerchantRequest(
                "CAT1", null, "Tên mới", "ACTIVE", null, null, 2L);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateCategory(request, "cat-1"));
        assertEquals("CATEGORY_VERSION_CONFLICT", ex.getMessage());
    }
}
