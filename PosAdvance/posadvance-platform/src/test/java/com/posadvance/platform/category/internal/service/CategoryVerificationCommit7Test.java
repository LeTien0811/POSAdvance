package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.internal.entity.Category;
import com.posadvance.platform.category.internal.repository.CategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import com.posadvance.platform.product.internal.service.ProductCategoryDependencyApiImpl;
import jakarta.persistence.LockModeType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/**
 * Commit 7/7 Category đợt 1: bổ sung kiểm chứng mục 7 kế hoạch còn
 * thiếu ở commit 1-6, ở mức unit (mock, không cần PostgreSQL):
 * N+1 số query cố định, khóa FOR SHARE/FOR UPDATE đúng annotation,
 * thứ tự khóa AB-BA của replace (Category tăng dần trước Product),
 * Phương án C khử trùng + lẫn tenant không UPDATE (rollback do
 * transaction REQUIRED của caller), replacement chuyển cả INACTIVE
 * theo đúng Merchant, dependency breakdown khử trùng. Phần cần DB
 * thật nằm ở {@link CategoryConcurrencyPgTest} (tự skip khi thiếu
 * env) và checklist UAT docs/category-dot1/UAT_CHECKLIST.md.
 * Test source phía Muse NOT_RUN; Owner chạy local theo báo cáo.
 */
class CategoryVerificationCommit7Test {

    private CurrentActorContext merchantActor() {
        return new CurrentActorContext("MERCHANT", "subject-1", "member-1", "merchant-1",
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, null, "working-1", "role-1");
    }

    private Category ownCategory(String id, long version) {
        return Category.builder().categoryId(id).code("FOOD").name("Thực phẩm")
                .status("ACTIVE").sortOrder(1).initialCategory(false)
                .ownerMerchantId("merchant-1").version(version).build();
    }

    @Test
    void selectableCheckUsesForShareAndEditUsesForUpdate() throws Exception {
        Lock share = CategoryRepository.class
                .getMethod("findByCategoryIdForShare", String.class)
                .getAnnotation(Lock.class);
        Lock update = CategoryRepository.class
                .getMethod("findByCategoryIdForUpdate", String.class)
                .getAnnotation(Lock.class);
        // FOR SHARE: nhiều request gắn cùng Category SYSTEM không xếp
        // hàng lẫn nhau; FOR UPDATE: sửa/ngưng/replace chặn chen giữa.
        assertEquals(LockModeType.PESSIMISTIC_READ, share.value());
        assertEquals(LockModeType.PESSIMISTIC_WRITE, update.value());
    }

    @Test
    void findSummariesByIdsTwentyIdsIsOneQuery() {
        CategoryRepository categories = mock(CategoryRepository.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(merchantActor());
        List<String> ids = IntStream.rangeClosed(1, 20)
                .mapToObj(i -> "cat-" + i).toList();
        when(categories.findSummariesByIdsForMerchant(eq("merchant-1"), any()))
                .thenReturn(ids.stream().map(id -> new CategorySummaryView(
                        id, "CODE", "Tên", "ACTIVE", true, 0, null)).toList());
        var query = new CategoryQueryApiImpl(categories,
                mock(ProductCategoryDependencyApi.class), actors,
                mock(OrganizationBranchApi.class));

        assertEquals(20, query.findSummariesByIds(ids).size());
        // Zero N+1: 20 id vẫn đúng một query projection có scope owner.
        verify(categories, times(1))
                .findSummariesByIdsForMerchant(eq("merchant-1"), any());
    }

    @Test
    void productCountTwentyCategoriesIsOneGroupByQueryScopedToMerchant() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var api = new ProductCategoryDependencyApiImpl(jdbc);
        List<String> ids = IntStream.rangeClosed(1, 20)
                .mapToObj(i -> "cat-" + i).toList();

        api.countProductsByCategoryIdsForMerchant("merchant-1", ids);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> params = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(1)).query(sql.capture(),
                any(RowCallbackHandler.class), params.capture());
        assertTrue(sql.getValue().contains("GROUP BY a.category_id"), sql.getValue());
        assertTrue(sql.getValue().contains("mpa.merchant_id = ?"), sql.getValue());
        assertTrue(sql.getValue().contains("p.status = 'ACTIVE'"), sql.getValue());
        // Param đầu là Merchant của WorkingContext, sau đó 20 categoryId:
        // không đếm xuyên tenant, không query theo từng Category.
        assertEquals(21, params.getValue().length);
        assertEquals("merchant-1", params.getValue()[0]);
    }

    @Test
    void dependencyCountDedupesProductsAndSplitsTemplateBranch() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Long.class),
                any(Object[].class))).thenReturn(4L);
        var api = new ProductCategoryDependencyApiImpl(jdbc);

        var summary = api.countActiveCategoryDependencies("cat-sys");

        assertEquals(4L, summary.activeProductCount());
        // Đợt 3B: mẫu đã hợp nhất vào products (initial_product=true)
        // và đếm ở nhánh Product; nhánh product_templates bỏ để
        // không đếm trùng nên publishedTemplateCount luôn 0 và chỉ
        // còn một query.
        assertEquals(0L, summary.publishedTemplateCount());
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(1)).queryForObject(sql.capture(), eq(Long.class),
                any(Object[].class));
        // Nhánh Product/initialProduct ACTIVE khử trùng theo product_id.
        // Không tên Merchant/Product nào rời khỏi API này, chỉ số
        // tổng hợp.
        assertTrue(sql.getValue().contains("COUNT(DISTINCT p.product_id)"));
        assertTrue(sql.getValue().contains("mpa.source_product_id"));
    }

    @Test
    void reassignSelectedDedupesSortsAndMovesOnlySelected() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(List.of("p-1", "p-2"), List.of("p-1", "p-2"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(2);
        var api = new ProductCategoryDependencyApiImpl(jdbc);

        int moved = api.reassignSelectedProducts("merchant-1", "cat-sys",
                "cat-copy", List.of("p-2", "p-1", "p-2", " ", "p-1"));

        assertEquals(2, moved);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> params = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(2)).queryForList(sql.capture(), eq(String.class),
                params.capture());
        // Khóa Product tăng dần trên danh sách đã khử trùng/sắp xếp.
        assertTrue(sql.getAllValues().get(0).contains("ORDER BY p.product_id ASC"));
        assertTrue(sql.getAllValues().get(0).contains("FOR UPDATE OF p"));
        assertEquals(List.of("merchant-1", "p-1", "p-2"),
                List.of(params.getAllValues().get(0)));
    }

    @Test
    void reassignSelectedCrossTenantProductIssuesNoUpdate() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // p-2 thuộc Merchant khác nên khóa theo Merchant chỉ trả p-1.
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(List.of("p-1"));
        var api = new ProductCategoryDependencyApiImpl(jdbc);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                api.reassignSelectedProducts("merchant-1", "cat-sys",
                        "cat-copy", List.of("p-1", "p-2")));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        // Chưa UPDATE dòng nào; exception trong transaction REQUIRED
        // của caller rollback cả bản sao vừa tạo ở copy-customize.
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void reassignAllMovesActiveAndInactiveOfOwnMerchantOnly() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // p-1 ACTIVE + p-2 INACTIVE cùng gắn nguồn: khóa trả cả hai.
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(List.of("p-1", "p-2"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(2);
        var api = new ProductCategoryDependencyApiImpl(jdbc);

        assertEquals(2, api.reassignAllMerchantProducts(
                "merchant-1", "cat-a", "cat-z"));

        ArgumentCaptor<String> lockSql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(1)).queryForList(lockSql.capture(), eq(String.class),
                any(Object[].class));
        // Không lọc status khi khóa: INACTIVE cũng chuyển, không còn
        // sản phẩm nào của Merchant trỏ vào Category đã ngưng.
        assertFalse(lockSql.getValue().contains("p.status"), lockSql.getValue());
        assertTrue(lockSql.getValue().contains("ORDER BY p.product_id ASC"));
        ArgumentCaptor<String> updateSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> updateParams =
                ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(1)).update(updateSql.capture(), updateParams.capture());
        assertTrue(updateSql.getValue().contains("mpa.merchant_id = ?"));
        assertEquals(List.of("cat-z", "cat-a", "merchant-1"),
                List.of(updateParams.getValue()));
    }

    @Test
    void replaceLocksCategoriesAscendingBeforeProductsAbBa() {
        CategoryRepository categories = mock(CategoryRepository.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        ProductCategoryDependencyApi dependencies =
                mock(ProductCategoryDependencyApi.class);
        when(actors.current()).thenReturn(merchantActor());
        // Nguồn cat-z, đích cat-a: phải khóa đích trước nguồn (tăng
        // dần) rồi mới tới Product, nên replace hai chiều A->B và
        // B->A không deadlock AB-BA.
        Category source = ownCategory("cat-z", 2L);
        Category target = ownCategory("cat-a", 0L);
        when(categories.findByCategoryIdForUpdate("cat-a"))
                .thenReturn(Optional.of(target));
        when(categories.findByCategoryIdForUpdate("cat-z"))
                .thenReturn(Optional.of(source));
        when(dependencies.reassignAllMerchantProducts("merchant-1", "cat-z", "cat-a"))
                .thenReturn(3);
        when(dependencies.countMerchantProductsByCategory("merchant-1", "cat-z"))
                .thenReturn(new ProductCategoryDependencyApi
                        .MerchantCategoryProductCounts(0, 0));
        when(categories.saveAndFlush(any(Category.class)))
                .thenAnswer(i -> i.getArgument(0));
        var write = new CategoryWriteApiWriteImpl(categories, actors,
                dependencies, mock(CategoryAuditWriter.class), mock(com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.class));

        assertEquals(3, write.replaceAndInactivate("cat-z",
                new CategoryReplacementRequest("cat-a", 2L, null)));
        assertEquals("INACTIVE", source.getStatus());

        InOrder order = inOrder(categories, dependencies);
        order.verify(categories).findByCategoryIdForUpdate("cat-a");
        order.verify(categories).findByCategoryIdForUpdate("cat-z");
        order.verify(dependencies)
                .reassignAllMerchantProducts("merchant-1", "cat-z", "cat-a");
        order.verify(dependencies)
                .countMerchantProductsByCategory("merchant-1", "cat-z");
    }

    @Test
    void emptyInputsNeverBuildInClause() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var api = new ProductCategoryDependencyApiImpl(jdbc);
        List<String> blanks = new ArrayList<>(List.of(" ", ""));
        blanks.add(null);

        assertEquals(0, api.reassignSelectedProducts(
                "merchant-1", "cat-a", "cat-b", blanks));
        assertTrue(api.countProductsByCategoryIdsForMerchant(
                "merchant-1", blanks).isEmpty());
        verify(jdbc, never()).query(anyString(),
                any(RowCallbackHandler.class), any(Object[].class));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}

