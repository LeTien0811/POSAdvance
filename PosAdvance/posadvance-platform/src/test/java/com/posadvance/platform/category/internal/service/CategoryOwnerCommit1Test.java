package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;

/**
 * Commit 1/7 Category đợt 1 (V5_137): owner_merchant_id là nguồn ownership
 * duy nhất. Tạo riêng ghi đúng owner và không dual-write assignment (service
 * không còn phụ thuộc MerchantCategoryRepository), tạo xong đọc danh
 * sách/chi tiết và sửa metadata được ngay, /use-initial no-op không insert,
 * ghi merchant-assignments trả 410, race trùng mã map 409.
 * Test source phía Muse NOT_RUN; Owner chạy local theo báo cáo Commit 1.
 */
class CategoryOwnerCommit1Test {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final ProductCategoryDependencyApi productAssignments =
            mock(ProductCategoryDependencyApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final CategoryQueryApiImpl query =
            new CategoryQueryApiImpl(categories, productAssignments, actors,
                    mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));
    private final CategoryWriteApiWriteImpl write = new CategoryWriteApiWriteImpl(
            categories, actors, mock(ProductCategoryDependencyApi.class),
            mock(CategoryAuditWriter.class), mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));

    private CurrentActorContext actor() {
        return new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_OWNER",
                MembershipDomain.MERCHANT, null, null, null, null, null, null,
                "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    private Category ownCategory() {
        return Category.builder().categoryId("cat-own").code("FOOD").name("Thực phẩm")
                .status("ACTIVE").sortOrder(1).initialCategory(false)
                .ownerMerchantId("merchant-1").version(0L).build();
    }

    @Test
    void createOwnCategoryWritesOwnerThenListDetailAndUpdateWork() {
        when(actors.current()).thenReturn(actor());
        when(categories.existsMerchantCategoryCode("merchant-1", "FOOD")).thenReturn(false);
        when(categories.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
            Category category = invocation.getArgument(0);
            category.setCategoryId("cat-own");
            category.setVersion(0L);
            return category;
        });

        var created = write.createCategory(new ManagerCategoryMerchantRequest(
                "FOOD", null, "Thực phẩm", "ACTIVE", null, 1));

        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(categories).saveAndFlush(captor.capture());
        assertEquals("merchant-1", captor.getValue().getOwnerMerchantId());
        assertEquals(false, captor.getValue().isInitialCategory());
        assertEquals("merchant-1", created.getMerchantId());

        // Đọc danh sách + chi tiết ngay sau tạo qua owner_merchant_id.
        Category own = ownCategory();
        when(categories.searchForContext(eq("merchant-1"), eq(true), eq(true),
                eq(false), isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(own), PageRequest.of(0, 10), 1));
        when(productAssignments.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-own")))
                .thenReturn(java.util.Map.of());
        var page = query.searchForMerchant(null, PageRequest.of(0, 10));
        assertEquals(1, page.getTotalElements());
        assertEquals("merchant-1", page.getContent().get(0).getMerchantId());

        when(categories.findByCategoryId("cat-own")).thenReturn(Optional.of(own));
        when(productAssignments.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-own")))
                .thenReturn(java.util.Map.of());
        assertEquals("FOOD", query.detail("cat-own").getCode());

        // Sửa metadata ngay sau tạo, không 404 vì ownership đọc từ cột mới.
        when(categories.findByCategoryIdForUpdate("cat-own")).thenReturn(Optional.of(own));
        var updated = write.updateCategory(new ManagerCategoryMerchantRequest(
                "FOOD", null, "Thực phẩm tươi", "ACTIVE", null, 2, 0L), "cat-own");
        assertEquals("Thực phẩm tươi", updated.getName());
        assertEquals("merchant-1", updated.getMerchantId());
    }

    @Test
    void systemCategoryHasNullOwnerAndIsUsableWithoutAdopt() {
        Category system = Category.builder().categoryId("cat-sys").code("SYS_FOOD")
                .name("Hệ thống").status("ACTIVE").initialCategory(true)
                .ownerMerchantId(null).version(0L).build();
        assertNull(system.getOwnerMerchantId());
        when(actors.current()).thenReturn(actor());
        when(categories.findByCategoryId("cat-sys")).thenReturn(Optional.of(system));
        when(productAssignments.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-sys")))
                .thenReturn(java.util.Map.of());
        assertNull(query.detail("cat-sys").getMerchantId());
        // lockActiveCategory: SYSTEM dùng trực tiếp, không cần adopt.
        when(categories.findByCategoryIdForShare("cat-sys")).thenReturn(Optional.of(system));
        write.lockActiveCategory("merchant-1", "cat-sys");
    }

    @Test
    void useInitialEndpointRemovedInCommit4() {
        // Commit 4/7 (2c): use-initial gỡ dứt điểm ở Backend, thay
        // bằng copy-customize; không còn method trên WriteApi.
        assertThrows(NoSuchMethodException.class, () ->
                com.posadvance.platform.category.api.CategoryWriteApi.class
                        .getMethod("useInitialCategory", String.class));
    }

    @Test
    void merchantAssignmentWriteIsGone() {
        var assignmentWrite = new MerchantCategoryAssignmentWriteApiImpl();
        BusinessException create = assertThrows(BusinessException.class,
                () -> assignmentWrite.createMerchantAssignment("merchant-1", "cat-sys"));
        assertEquals(HttpStatus.GONE, create.getStatus());
        assertEquals("CATEGORY_ADOPTION_REMOVED", create.getMessage());
        BusinessException update = assertThrows(BusinessException.class,
                () -> assignmentWrite.updateMerchantAssignment(null));
        assertEquals(HttpStatus.GONE, update.getStatus());
    }

    @Test
    void duplicateCodeRaceMapsToConflictNot500() {
        when(actors.current()).thenReturn(actor());
        when(categories.existsMerchantCategoryCode("merchant-1", "FOOD")).thenReturn(false);
        when(categories.saveAndFlush(any(Category.class)))
                .thenThrow(new DataIntegrityViolationException("uq_categories_merchant_owner_code_lower"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> write.createCategory(new ManagerCategoryMerchantRequest(
                        "FOOD", null, "Thực phẩm", "ACTIVE", null, 0)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CATEGORY_CODE_ALREADY_EXISTS", ex.getMessage());
    }
}
