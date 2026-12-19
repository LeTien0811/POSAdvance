package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.category.api.dto.SystemCategoryStatusRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryUpsertRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi.SystemCategoryDependencyPreview;

/**
 * Commit 3/7 (2b) Backend System Category: CRUD SYSTEM, SYS_ bắt buộc,
 * mã bất biến, expectedVersion bắt buộc, reason bắt buộc, ngưng chặn
 * 409 breakdown tổng hợp, anti-enumeration Category riêng, audit cùng
 * transaction. Test source, Muse-side NOT_RUN.
 */
class SystemCategoryCommit3Test {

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

    private Category systemCategory(long version) {
        return Category.builder().categoryId("cat-sys-1").code("SYS_FOOD")
                .name("Thực phẩm").status("ACTIVE").sortOrder(1)
                .initialCategory(true).ownerMerchantId(null).version(version).build();
    }

    private Category merchantCategory() {
        return Category.builder().categoryId("cat-m-1").code("FOOD")
                .name("Food").status("ACTIVE").sortOrder(0)
                .initialCategory(false).ownerMerchantId("merchant-1").version(0L).build();
    }

    @Test
    void customerActorCannotUseSystemDirectory() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_OWNER",
                MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, null, null, null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.search(null, null, PageRequest.of(0, 10)));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void searchNormalizesKeywordAndStatusForLocateQuery() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.searchForSystem(eq("thực"), eq("ACTIVE"), any()))
                .thenReturn(new PageImpl<>(java.util.List.of(systemCategory(0L))));
        var page = service.search("  Thực  ", "active", PageRequest.of(0, 10));
        assertEquals(1, page.getTotalElements());
        assertThrows(BusinessException.class,
                () -> service.search(null, "ARCHIVED", PageRequest.of(0, 10)));
    }

    @Test
    void createRequiresSysPrefix() {
        when(actors.current()).thenReturn(systemActor());
        var request = new SystemCategoryUpsertRequest(
                "FOOD", null, "Thực phẩm", null, 0, null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CATEGORY_CODE_SYS_PREFIX_REQUIRED", ex.getMessage());
    }

    @Test
    void createDuplicateCodeAndRaceBothConflict() {
        when(actors.current()).thenReturn(systemActor());
        var request = new SystemCategoryUpsertRequest(
                "sys_food", null, "Thực phẩm", null, 0, null);
        when(categories.existsByCodeIgnoreCaseAndInitialCategoryTrue("sys_food"))
                .thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CATEGORY_CODE_ALREADY_EXISTS", ex.getMessage());

        when(categories.existsByCodeIgnoreCaseAndInitialCategoryTrue("sys_food"))
                .thenReturn(false);
        when(categories.saveAndFlush(any(Category.class)))
                .thenThrow(new DataIntegrityViolationException("unique"));
        ex = assertThrows(BusinessException.class, () -> service.create(request));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CATEGORY_CODE_ALREADY_EXISTS", ex.getMessage());
    }

    @Test
    void createWritesAuditInSameTransaction() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.saveAndFlush(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var created = service.create(new SystemCategoryUpsertRequest(
                " SYS_DRINK ", " RETAIL ", "Đồ uống", null, 2, null));
        assertEquals("SYS_DRINK", created.code());
        assertEquals("ACTIVE", created.status());
        verify(audit).write(eq("sys-member-1"), eq("SYSTEM"), eq("SYSTEM"),
                eq(null), eq("CREATE"), eq(null), any(Category.class),
                eq(null), eq(null), eq(null));
    }

    @Test
    void detailAndUpdateOfMerchantCategoryLookNotFound() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.findByCategoryId("cat-m-1"))
                .thenReturn(Optional.of(merchantCategory()));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.detail("cat-m-1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());

        when(categories.findByCategoryIdForUpdate("cat-m-1"))
                .thenReturn(Optional.of(merchantCategory()));
        ex = assertThrows(BusinessException.class, () -> service.update("cat-m-1",
                new SystemCategoryUpsertRequest(null, null, "Mới", null, null, 0L)));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void updateRequiresExpectedVersionAndImmutableCode() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.findByCategoryIdForUpdate("cat-sys-1"))
                .thenReturn(Optional.of(systemCategory(3L)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update("cat-sys-1", new SystemCategoryUpsertRequest(
                        null, null, "Tên mới", null, null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CATEGORY_EXPECTED_VERSION_REQUIRED", ex.getMessage());

        ex = assertThrows(BusinessException.class,
                () -> service.update("cat-sys-1", new SystemCategoryUpsertRequest(
                        null, null, "Tên mới", null, null, 2L)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CATEGORY_VERSION_CONFLICT", ex.getMessage());

        ex = assertThrows(BusinessException.class,
                () -> service.update("cat-sys-1", new SystemCategoryUpsertRequest(
                        "SYS_OTHER", null, "Tên mới", null, null, 3L)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CATEGORY_CODE_IMMUTABLE", ex.getMessage());
    }

    @Test
    void changeStatusRequiresReasonOneToFiveHundred() {
        when(actors.current()).thenReturn(systemActor());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.changeStatus("cat-sys-1",
                        new SystemCategoryStatusRequest("INACTIVE", "  ", 0L)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CATEGORY_REASON_REQUIRED", ex.getMessage());

        ex = assertThrows(BusinessException.class,
                () -> service.changeStatus("cat-sys-1",
                        new SystemCategoryStatusRequest(
                                "INACTIVE", "x".repeat(501), 0L)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void inactivateBlockedByAggregateDependenciesOnly() {
        when(actors.current()).thenReturn(systemActor());
        when(categories.findByCategoryIdForUpdate("cat-sys-1"))
                .thenReturn(Optional.of(systemCategory(1L)));
        when(dependencies.previewSystemCategoryDependencies("cat-sys-1"))
                .thenReturn(new SystemCategoryDependencyPreview(4L, 1L, 2L, 0L));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.changeStatus("cat-sys-1",
                        new SystemCategoryStatusRequest("INACTIVE", "Ngưng dùng", 1L)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(4L, ex.getDetails().get("activeProductCount"));
        assertEquals(2L, ex.getDetails().get("publishedTemplateCount"));
        assertEquals(1L, ex.getDetails().get("inactiveProductCount"));
        assertEquals(7L, ex.getDetails().get("totalCount"));
        verify(audit, never()).write(any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any());
    }

    @Test
    void inactivateWithoutDependenciesWritesAuditWithTrimmedReason() {
        when(actors.current()).thenReturn(systemActor());
        Category category = systemCategory(1L);
        when(categories.findByCategoryIdForUpdate("cat-sys-1"))
                .thenReturn(Optional.of(category));
        when(dependencies.previewSystemCategoryDependencies("cat-sys-1"))
                .thenReturn(new SystemCategoryDependencyPreview(0L, 0L, 0L, 0L));
        when(categories.saveAndFlush(category)).thenReturn(category);
        var result = service.changeStatus("cat-sys-1",
                new SystemCategoryStatusRequest("INACTIVE", "  Ngưng dùng  ", 1L));
        assertEquals("INACTIVE", result.status());
        verify(audit).write(eq("sys-member-1"), eq("SYSTEM"), eq("SYSTEM"),
                eq(null), eq("STATUS_CHANGE"), any(Category.class),
                eq(category), eq(null), eq(null), eq("Ngưng dùng"));
    }
}
