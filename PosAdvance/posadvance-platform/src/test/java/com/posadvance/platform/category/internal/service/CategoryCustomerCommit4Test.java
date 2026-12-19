package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.category.api.dto.CategoryCopyCustomizeRequest;
import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategoryStatusRequest;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;

/**
 * Commit 4/7 (2c) Category đợt 1: ma trận WorkingContext
 * GROUP/MERCHANT/STORE, copy-on-customize Phương án C, replacement
 * sang SYSTEM không adopt, expectedVersion/reason, anti-enumeration.
 * Test source phía Muse NOT_RUN; Owner chạy local theo báo cáo.
 */
class CategoryCustomerCommit4Test {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final ProductCategoryDependencyApi dependencies =
            mock(ProductCategoryDependencyApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final CategoryAuditWriter audit = mock(CategoryAuditWriter.class);
    private final CategoryQueryApiImpl query =
            new CategoryQueryApiImpl(categories, dependencies, actors, branches);
    private final CategoryWriteApiWriteImpl write =
            new CategoryWriteApiWriteImpl(categories, actors, dependencies, audit, branches);

    private CurrentActorContext merchantActor() {
        return new CurrentActorContext("MERCHANT", "subject-1", "member-1", "merchant-1",
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, null, "working-1", "role-1");
    }

    private CurrentActorContext groupActor() {
        return new CurrentActorContext("GROUP", "subject-1", "member-1", null,
                "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    private CurrentActorContext storeActor() {
        return new CurrentActorContext("STORE", "subject-1", "member-1", "merchant-1",
                "STORE_STAFF", MembershipDomain.STORE, "store-1", null, null, null,
                null, null, "issuer", "ACTIVE", null, null, null, "working-1", "role-1");
    }

    private Category systemCategory(String status) {
        return Category.builder().categoryId("cat-sys").code("SYS_FOOD").name("Hệ thống")
                .status(status).sortOrder(0).initialCategory(true)
                .ownerMerchantId(null).version(1L).build();
    }

    private Category ownCategory(String id, String owner, String status, long version) {
        return Category.builder().categoryId(id).code("FOOD").name("Thực phẩm")
                .status(status).sortOrder(1).initialCategory(false)
                .ownerMerchantId(owner).version(version).build();
    }

    @Test
    void groupSystemTabWithoutChildHasNullProductCountAndReadOnlyFlags() {
        when(actors.current()).thenReturn(groupActor());
        when(categories.searchForContext(isNull(), eq(true), eq(false), eq(false),
                isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(systemCategory("ACTIVE")),
                        PageRequest.of(0, 10), 1));

        var page = query.search(null, null, "SYSTEM", null, PageRequest.of(0, 10));

        assertNull(page.getContent().get(0).getProductCount());
        assertFalse(page.getContent().get(0).isEditable());
        assertFalse(page.getContent().get(0).isCopyable());
        assertTrue(page.getContent().get(0).getDisabledReason().contains("Hệ Thống Kinh Doanh"));
        verify(dependencies, never()).countProductsByCategoryIdsForMerchant(any(), any());
    }

    @Test
    void groupMerchantTabRequiresChildAndCountsByChild() {
        when(actors.current()).thenReturn(groupActor());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> query.search(null, null, "MERCHANT", null, PageRequest.of(0, 10)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("CATEGORY_MERCHANT_FILTER_REQUIRED", ex.getErrorCode());

        when(branches.findActiveMerchantIdsInGroup("group-1"))
                .thenReturn(List.of("merchant-1", "merchant-2"));
        Category childOwn = ownCategory("cat-own", "merchant-2", "INACTIVE", 0L);
        when(categories.searchForContext(eq("merchant-2"), eq(false), eq(true), eq(false),
                isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(childOwn), PageRequest.of(0, 10), 1));
        when(dependencies.countProductsByCategoryIdsForMerchant("merchant-2", List.of("cat-own")))
                .thenReturn(Map.of("cat-own", 3L));

        var page = query.search(null, null, "MERCHANT", "merchant-2", PageRequest.of(0, 10));
        assertEquals(3L, page.getContent().get(0).getProductCount());
        assertFalse(page.getContent().get(0).isEditable());

        // Merchant con ngoài Group: 404, không lộ tồn tại.
        BusinessException outside = assertThrows(BusinessException.class,
                () -> query.search(null, null, "MERCHANT", "merchant-9", PageRequest.of(0, 10)));
        assertEquals(HttpStatus.NOT_FOUND, outside.getStatus());
    }

    @Test
    void groupAndStoreWritesAreForbiddenWithVietnameseReason() {
        when(actors.current()).thenReturn(groupActor());
        BusinessException group = assertThrows(BusinessException.class, () ->
                write.createCategory(new ManagerCategoryMerchantRequest(
                        "FOOD", null, "Thực phẩm", null, null, 0)));
        assertEquals(HttpStatus.FORBIDDEN, group.getStatus());
        assertEquals("CATEGORY_CONTEXT_READ_ONLY", group.getErrorCode());

        when(actors.current()).thenReturn(storeActor());
        BusinessException store = assertThrows(BusinessException.class, () ->
                write.changeStatus("cat-own", new CategoryStatusRequest("INACTIVE", null, 0L)));
        assertEquals(HttpStatus.FORBIDDEN, store.getStatus());
        assertTrue(store.getMessage().contains("Điểm Kinh Doanh"));
    }

    @Test
    void storeListIsOwnActiveOnly() {
        when(actors.current()).thenReturn(storeActor());
        when(categories.searchForContext(eq("merchant-1"), eq(true), eq(true), eq(true),
                isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(ownCategory("cat-own", "merchant-1", "ACTIVE", 0L)),
                        PageRequest.of(0, 10), 1));
        when(dependencies.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-own")))
                .thenReturn(Map.of());
        var page = query.search(null, null, null, "merchant-9", PageRequest.of(0, 10));
        assertEquals(1, page.getTotalElements());
        assertFalse(page.getContent().get(0).isStatusEditable());
    }

    @Test
    void merchantListFlagsAndKeywordLiteralNormalization() {
        when(actors.current()).thenReturn(merchantActor());
        when(categories.searchForContext(eq("merchant-1"), eq(true), eq(true), eq(false),
                eq("50%_x"), eq("ACTIVE"), any()))
                .thenReturn(new PageImpl<>(List.of(systemCategory("ACTIVE"),
                        ownCategory("cat-own", "merchant-1", "ACTIVE", 0L)),
                        PageRequest.of(0, 10), 2));
        when(dependencies.countProductsByCategoryIdsForMerchant(
                "merchant-1", List.of("cat-sys", "cat-own")))
                .thenReturn(Map.of("cat-sys", 2L));
        var page = query.search(" 50%_X ", "active", null, null, PageRequest.of(0, 10));
        assertTrue(page.getContent().get(0).isCopyable());
        assertFalse(page.getContent().get(0).isEditable());
        assertEquals(2L, page.getContent().get(0).getProductCount());
        assertTrue(page.getContent().get(1).isEditable());
        assertEquals(0L, page.getContent().get(1).getProductCount());
        assertNull(page.getContent().get(1).getDisabledReason());
    }

    @Test
    void copyCustomizeDedupesProductsAndAudits() {
        when(actors.current()).thenReturn(merchantActor());
        when(categories.existsMerchantCategoryCode("merchant-1", "FOOD")).thenReturn(false);
        when(categories.findByCategoryIdForShare("cat-sys"))
                .thenReturn(Optional.of(systemCategory("ACTIVE")));
        when(categories.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
            Category category = invocation.getArgument(0);
            category.setCategoryId("cat-copy");
            category.setVersion(0L);
            return category;
        });
        when(dependencies.reassignSelectedProducts("merchant-1", "cat-sys", "cat-copy",
                List.of("p-1", "p-2"))).thenReturn(2);
        when(dependencies.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-copy")))
                .thenReturn(Map.of("cat-copy", 2L));

        var response = write.copyCustomize("cat-sys", new CategoryCopyCustomizeRequest(
                "FOOD", "Thực phẩm riêng", null, null, 1,
                List.of("p-1", " p-1 ", "", "p-2")));

        assertEquals("merchant-1", response.getMerchantId());
        assertEquals(2, response.getMovedProductCount());
        assertEquals(2L, response.getProductCount());
        verify(audit).write(eq("member-1"), eq("CUSTOMER"), eq("MERCHANT"),
                eq("merchant-1"), eq("COPY_CUSTOMIZE"), any(), any(),
                isNull(), eq(2), isNull());
    }

    @Test
    void copyCustomizeRejectsSysCodeInactiveSourceAndOtherMerchantSource() {
        when(actors.current()).thenReturn(merchantActor());
        BusinessException sys = assertThrows(BusinessException.class, () ->
                write.copyCustomize("cat-sys", new CategoryCopyCustomizeRequest(
                        "sys_food", "X", null, null, 0, List.of())));
        assertEquals(HttpStatus.BAD_REQUEST, sys.getStatus());

        when(categories.existsMerchantCategoryCode("merchant-1", "FOOD")).thenReturn(false);
        when(categories.findByCategoryIdForShare("cat-sys"))
                .thenReturn(Optional.of(systemCategory("INACTIVE")));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                write.copyCustomize("cat-sys", new CategoryCopyCustomizeRequest(
                        "FOOD", "X", null, null, 0, List.of()))).getStatus());

        when(categories.findByCategoryIdForShare("cat-other"))
                .thenReturn(Optional.of(ownCategory("cat-other", "merchant-2", "ACTIVE", 0L)));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(BusinessException.class, () ->
                write.copyCustomize("cat-other", new CategoryCopyCustomizeRequest(
                        "FOOD", "X", null, null, 0, List.of()))).getStatus());
    }

    @Test
    void updateAndStatusRequireExpectedVersionAndReasonLimit() {
        when(actors.current()).thenReturn(merchantActor());
        Category own = ownCategory("cat-own", "merchant-1", "ACTIVE", 3L);
        when(categories.findByCategoryIdForUpdate("cat-own")).thenReturn(Optional.of(own));

        BusinessException missing = assertThrows(BusinessException.class, () ->
                write.updateCategory(new ManagerCategoryMerchantRequest(
                        "FOOD", null, "Mới", null, null, null), "cat-own"));
        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        assertEquals("CATEGORY_EXPECTED_VERSION_REQUIRED", missing.getMessage());

        BusinessException stale = assertThrows(BusinessException.class, () ->
                write.changeStatus("cat-own", new CategoryStatusRequest("INACTIVE", null, 2L)));
        assertEquals(HttpStatus.CONFLICT, stale.getStatus());

        BusinessException longReason = assertThrows(BusinessException.class, () ->
                write.changeStatus("cat-own",
                        new CategoryStatusRequest("INACTIVE", "x".repeat(501), 3L)));
        assertEquals(HttpStatus.BAD_REQUEST, longReason.getStatus());

        // Sửa SYSTEM: 403; của Merchant khác: 404.
        when(categories.findByCategoryIdForUpdate("cat-sys"))
                .thenReturn(Optional.of(systemCategory("ACTIVE")));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class, () ->
                write.updateCategory(new ManagerCategoryMerchantRequest(
                        null, null, "Mới", null, null, null, 1L), "cat-sys")).getStatus());
        when(categories.findByCategoryIdForUpdate("cat-other"))
                .thenReturn(Optional.of(ownCategory("cat-other", "merchant-2", "ACTIVE", 0L)));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(BusinessException.class, () ->
                write.changeStatus("cat-other",
                        new CategoryStatusRequest("INACTIVE", null, 0L))).getStatus());
    }

    @Test
    void replaceToSystemActiveWithoutAdoptLocksAscendingAndAudits() {
        when(actors.current()).thenReturn(merchantActor());
        Category source = ownCategory("cat-a", "merchant-1", "ACTIVE", 2L);
        Category system = systemCategory("ACTIVE");
        system.setCategoryId("cat-z");
        when(categories.findByCategoryIdForUpdate("cat-a")).thenReturn(Optional.of(source));
        when(categories.findByCategoryIdForUpdate("cat-z")).thenReturn(Optional.of(system));
        when(dependencies.reassignAllMerchantProducts("merchant-1", "cat-a", "cat-z"))
                .thenReturn(5);
        when(dependencies.countMerchantProductsByCategory("merchant-1", "cat-a"))
                .thenReturn(new ProductCategoryDependencyApi.MerchantCategoryProductCounts(0, 0));
        when(categories.saveAndFlush(any(Category.class))).thenAnswer(i -> i.getArgument(0));

        int moved = write.replaceAndInactivate("cat-a",
                new CategoryReplacementRequest("cat-z", 2L, " gộp danh mục "));

        assertEquals(5, moved);
        assertEquals("INACTIVE", source.getStatus());
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(audit).write(eq("member-1"), eq("CUSTOMER"), eq("MERCHANT"),
                eq("merchant-1"), eq("REPLACE_AND_INACTIVATE"), any(), any(),
                eq("cat-z"), eq(5), reason.capture());
        assertEquals("gộp danh mục", reason.getValue());
    }

    @Test
    void replaceRejectsInactiveOrOtherMerchantTargetAndMissingVersion() {
        when(actors.current()).thenReturn(merchantActor());
        Category source = ownCategory("cat-a", "merchant-1", "ACTIVE", 2L);
        when(categories.findByCategoryIdForUpdate("cat-a")).thenReturn(Optional.of(source));
        when(categories.findByCategoryIdForUpdate("cat-z"))
                .thenReturn(Optional.of(ownCategory("cat-z", "merchant-2", "ACTIVE", 0L)));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(BusinessException.class, () ->
                write.replaceAndInactivate("cat-a",
                        new CategoryReplacementRequest("cat-z", 2L, null))).getStatus());

        when(categories.findByCategoryIdForUpdate("cat-z"))
                .thenReturn(Optional.of(ownCategory("cat-z", "merchant-1", "INACTIVE", 0L)));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                write.replaceAndInactivate("cat-a",
                        new CategoryReplacementRequest("cat-z", 2L, null))).getStatus());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                write.replaceAndInactivate("cat-a",
                        new CategoryReplacementRequest("cat-z", null, null))).getStatus());
        verify(dependencies, never()).reassignAllMerchantProducts(any(), any(), any());
    }

    @Test
    void previewIsMerchantOnlyAndSplitsCounts() {
        when(actors.current()).thenReturn(groupActor());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> write.previewReplacement("cat-own")).getStatus());

        when(actors.current()).thenReturn(merchantActor());
        when(categories.findByCategoryId("cat-own"))
                .thenReturn(Optional.of(ownCategory("cat-own", "merchant-1", "ACTIVE", 0L)));
        when(dependencies.countMerchantProductsByCategory("merchant-1", "cat-own"))
                .thenReturn(new ProductCategoryDependencyApi.MerchantCategoryProductCounts(2, 1));
        var preview = write.previewReplacement("cat-own");
        assertEquals(2, preview.activeCount());
        assertEquals(1, preview.inactiveCount());
        assertEquals(3, preview.totalCount());
    }

    /**
     * Hồi quy lỗi 400 khi chuyển Hệ Thống -> Chuỗi/Điểm: actor vẫn
     * mang membershipScope GROUP nhưng header tab là MERCHANT/STORE
     * con trong nhánh thì danh sách riêng nạp theo Merchant đích,
     * không đòi tham số lọc merchantId như ở cấp Hệ Thống.
     */
    @Test
    void groupOwnerSwitchedToMerchantOrStoreListsOwnWithoutMerchantFilter() {
        when(actors.current()).thenReturn(groupActor());
        when(branches.findActiveMerchantBranch("merchant-1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
        when(branches.findActiveStoreBranch("store-1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
        when(categories.searchForContext(eq("merchant-1"), eq(false), eq(true), eq(false),
                isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(ownCategory("cat-own", "merchant-1", "ACTIVE", 0L)),
                        PageRequest.of(0, 20), 1));
        when(categories.searchForContext(eq("merchant-1"), eq(false), eq(true), eq(true),
                isNull(), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(ownCategory("cat-own", "merchant-1", "ACTIVE", 0L)),
                        PageRequest.of(0, 20), 1));
        when(dependencies.countProductsByCategoryIdsForMerchant("merchant-1", List.of("cat-own")))
                .thenReturn(Map.of("cat-own", 1L));

        var merchantPage = query.search(null, null, "MERCHANT", null,
                PageRequest.of(0, 20), "MERCHANT", "merchant-1");
        assertEquals(1, merchantPage.getTotalElements());
        assertTrue(merchantPage.getContent().get(0).isEditable());

        var storePage = query.search(null, null, "MERCHANT", null,
                PageRequest.of(0, 20), "STORE", "store-1");
        assertEquals(1, storePage.getTotalElements());
        assertFalse(storePage.getContent().get(0).isEditable());

        // Đích ngoài nhánh Hệ Thống: 403 WORKSPACE_CONTEXT_REVOKED.
        when(branches.findActiveMerchantBranch("merchant-9")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-9", "merchant-9", null)));
        BusinessException revoked = assertThrows(BusinessException.class, () ->
                query.search(null, null, "MERCHANT", null,
                        PageRequest.of(0, 20), "MERCHANT", "merchant-9"));
        assertEquals(HttpStatus.FORBIDDEN, revoked.getStatus());
        assertEquals("WORKSPACE_CONTEXT_REVOKED", revoked.getErrorCode());
    }

    /** GROUP_OWNER ở cấp Chuỗi ghi được; ở cấp Điểm vẫn chỉ đọc. */
    @Test
    void groupOwnerSwitchedToMerchantCanWriteButStoreStaysReadOnly() {
        when(actors.current()).thenReturn(groupActor());
        when(branches.findActiveMerchantBranch("merchant-1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
        when(branches.findActiveStoreBranch("store-1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
        when(categories.existsMerchantCategoryCode("merchant-1", "FOOD")).thenReturn(false);
        when(categories.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
            Category category = invocation.getArgument(0);
            category.setCategoryId("cat-new");
            category.setVersion(0L);
            return category;
        });

        var created = write.createCategory(new ManagerCategoryMerchantRequest(
                "FOOD", null, "Thực phẩm", null, null, 0), "MERCHANT", "merchant-1");
        assertEquals("merchant-1", created.getMerchantId());

        BusinessException store = assertThrows(BusinessException.class, () ->
                write.createCategory(new ManagerCategoryMerchantRequest(
                        "DRINK", null, "Đồ uống", null, null, 0), "STORE", "store-1"));
        assertEquals(HttpStatus.FORBIDDEN, store.getStatus());
        assertEquals("CATEGORY_CONTEXT_READ_ONLY", store.getErrorCode());
    }
}
