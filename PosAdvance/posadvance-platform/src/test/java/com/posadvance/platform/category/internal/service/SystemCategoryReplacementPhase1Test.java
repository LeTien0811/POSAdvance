package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.category.api.dto.SystemCategoryReplacementRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi.SystemCategoryDependencyPreview;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi.SystemCategoryReassignment;

/**
 * Phase 1: ngưng danh mục hệ thống kèm thay thế. Preview breakdown
 * tổng hợp, đích phải danh mục hệ thống ACTIVE (danh mục riêng 404),
 * reason + expectedVersion bắt buộc, khóa Category tăng dần trước khi
 * chuyển phụ thuộc, đếm lại 0 mới ngưng, audit REPLACE_AND_INACTIVATE
 * kèm moved product/template. Test source, Muse-side NOT_RUN.
 */
class SystemCategoryReplacementPhase1Test {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final ProductCategoryDependencyApi dependencies =
            mock(ProductCategoryDependencyApi.class);
    private final CategoryAuditWriter audit = mock(CategoryAuditWriter.class);
    private final SystemCategoryApiImpl service =
            new SystemCategoryApiImpl(categories, actors, dependencies, audit);

    private CurrentActorContext systemActor() {
        return new CurrentActorContext("SYSTEM", "subject-1", "sys-member-1", null,
                "SYSTEM_ADMIN", MembershipDomain.SYSTEM, null, null, null, 1L,
                null, null, "issuer", "ACTIVE", null, null, null, null, null);
    }

    private Category systemCategory(String id, String status, long version) {
        return Category.builder().categoryId(id).code("SYS_" + id)
                .name("Danh mục " + id).status(status).sortOrder(1)
                .initialCategory(true).ownerMerchantId(null).version(version).build();
    }

    @Test
    void previewReturnsAggregateBreakdownOnly() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.findByCategoryId("cat-a"))
                .thenReturn(Optional.of(systemCategory("cat-a", "ACTIVE", 2L)));
        when(dependencies.previewSystemCategoryDependencies("cat-a"))
                .thenReturn(new SystemCategoryDependencyPreview(3L, 2L, 1L, 4L));
        var preview = service.previewReplacement("cat-a");
        assertEquals(10L, preview.totalCount());
        assertEquals(true, preview.replacementRequired());
    }

    @Test
    void replaceRequiresReasonVersionAndTargetWhenDependenciesExist() {
        when(actors.current()).thenReturn(systemActor());
        var noReason = assertThrows(BusinessException.class,
                () -> service.replaceAndInactivate("cat-a",
                        new SystemCategoryReplacementRequest("cat-b", 2L, "  ")));
        assertEquals("CATEGORY_REASON_REQUIRED", noReason.getMessage());

        when(categories.findByCategoryIdForUpdate("cat-a"))
                .thenReturn(Optional.of(systemCategory("cat-a", "ACTIVE", 2L)));
        var noVersion = assertThrows(BusinessException.class,
                () -> service.replaceAndInactivate("cat-a",
                        new SystemCategoryReplacementRequest(null, null, "Chuẩn hóa")));
        assertEquals("CATEGORY_EXPECTED_VERSION_REQUIRED", noVersion.getMessage());

        when(dependencies.previewSystemCategoryDependencies("cat-a"))
                .thenReturn(new SystemCategoryDependencyPreview(0L, 1L, 0L, 0L));
        var noTarget = assertThrows(BusinessException.class,
                () -> service.replaceAndInactivate("cat-a",
                        new SystemCategoryReplacementRequest(null, 2L, "Chuẩn hóa")));
        assertEquals(HttpStatus.BAD_REQUEST, noTarget.getStatus());
        verify(dependencies, never()).reassignSystemCategoryDependencies(any(), any());
    }

    @Test
    void replaceRejectsMerchantTargetAsNotFoundAndInactiveTarget() {
        when(actors.current()).thenReturn(systemActor());
        Category merchant = Category.builder().categoryId("cat-m").code("FOOD")
                .name("Food").status("ACTIVE").initialCategory(false)
                .ownerMerchantId("merchant-1").version(0L).build();
        when(categories.findByCategoryIdForUpdate("cat-m"))
                .thenReturn(Optional.of(merchant));
        var ex = assertThrows(BusinessException.class,
                () -> service.replaceAndInactivate("cat-z",
                        new SystemCategoryReplacementRequest("cat-m", 0L, "Chuẩn hóa")));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());

        when(categories.findByCategoryIdForUpdate("cat-a"))
                .thenReturn(Optional.of(systemCategory("cat-a", "ACTIVE", 2L)));
        when(categories.findByCategoryIdForUpdate("cat-b"))
                .thenReturn(Optional.of(systemCategory("cat-b", "INACTIVE", 0L)));
        ex = assertThrows(BusinessException.class,
                () -> service.replaceAndInactivate("cat-a",
                        new SystemCategoryReplacementRequest("cat-b", 2L, "Chuẩn hóa")));
        assertEquals("CATEGORY_INACTIVE", ex.getMessage());
    }

    @Test
    void replaceLocksCategoriesAscendingMovesRecountsAndAudits() {
        when(actors.current()).thenReturn(systemActor());
        Category source = systemCategory("cat-b", "ACTIVE", 5L);
        Category target = systemCategory("cat-a", "ACTIVE", 1L);
        when(categories.findByCategoryIdForUpdate("cat-a"))
                .thenReturn(Optional.of(target));
        when(categories.findByCategoryIdForUpdate("cat-b"))
                .thenReturn(Optional.of(source));
        when(dependencies.previewSystemCategoryDependencies("cat-b"))
                .thenReturn(new SystemCategoryDependencyPreview(3L, 2L, 1L, 1L))
                .thenReturn(new SystemCategoryDependencyPreview(0L, 0L, 0L, 0L));
        when(dependencies.reassignSystemCategoryDependencies("cat-b", "cat-a"))
                .thenReturn(new SystemCategoryReassignment(5, 2));
        when(categories.saveAndFlush(source)).thenReturn(source);

        var result = service.replaceAndInactivate("cat-b",
                new SystemCategoryReplacementRequest("cat-a", 5L, "  Chuẩn hóa  "));

        assertEquals("INACTIVE", result.category().status());
        assertEquals(5, result.movedProductCount());
        assertEquals(2, result.movedTemplateCount());
        var order = inOrder(categories, dependencies);
        order.verify(categories).findByCategoryIdForUpdate("cat-a");
        order.verify(categories).findByCategoryIdForUpdate("cat-b");
        order.verify(dependencies).reassignSystemCategoryDependencies("cat-b", "cat-a");
        verify(audit).write(eq("sys-member-1"), eq("SYSTEM"), eq("SYSTEM"),
                eq(null), eq("REPLACE_AND_INACTIVATE"), any(Category.class),
                eq(source), eq("cat-a"), eq(5), eq(2), eq("Chuẩn hóa"));
    }

    @Test
    void replaceWithoutDependenciesNeedsNoTarget() {
        when(actors.current()).thenReturn(systemActor());
        Category source = systemCategory("cat-a", "ACTIVE", 0L);
        when(categories.findByCategoryIdForUpdate("cat-a"))
                .thenReturn(Optional.of(source));
        when(dependencies.previewSystemCategoryDependencies("cat-a"))
                .thenReturn(new SystemCategoryDependencyPreview(0L, 0L, 0L, 0L));
        when(categories.saveAndFlush(source)).thenReturn(source);
        var result = service.replaceAndInactivate("cat-a",
                new SystemCategoryReplacementRequest(null, 0L, "Không còn dùng"));
        assertEquals(0, result.movedProductCount());
        verify(dependencies, never()).reassignSystemCategoryDependencies(any(), any());
    }
}
