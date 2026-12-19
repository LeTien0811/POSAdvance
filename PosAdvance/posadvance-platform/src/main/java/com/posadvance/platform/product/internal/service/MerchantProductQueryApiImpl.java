package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cài đặt cổng đọc Product theo Merchant (PRD-03, PRD F1/F2).
 *
 * <p>Projection {@link ProductSummaryDto} chỉ được tạo khi đủ dữ liệu thật:
 * quan hệ ownership Merchant–Product (kèm cờ theo dõi tồn kho), đúng một
 * Category hiện hành và trạng thái thuộc tập đóng ACTIVE/INACTIVE. Thiếu
 * một phần, bản ghi bị loại khỏi kết quả tra cứu đơn lẻ/theo lô thay vì
 * trình bày dữ liệu chưa xác minh; riêng tìm kiếm phân trang phải báo lỗi
 * vì loại phần tử sau khi đã đếm sẽ làm sai total. {@code storeId} để trống
 * vì catalog thuộc phạm vi Merchant dùng chung cho các Store.
 * {@code sourceTemplateId} để trống: trường {@code initialProduct} của
 * Product chưa được xác minh là cùng nghĩa với Product mẫu nguồn, không tự
 * suy diễn ánh xạ này (BLOCKED_DECISION trong báo cáo catalog-integration-fix).</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MerchantProductQueryApiImpl implements MerchantProductQueryApi {

    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final CategoryQueryApi categoryQueryApi;
    private final ProductCategoryAssignmentQueryApi productCategoryQueryApi;
    private final CurrentActorContextProvider actorProvider;

    // --- Hàm phụ trợ: kiểm tra đầu vào và phạm vi actor ---

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * Merchant của actor đã xác minh cho các truy vấn tra theo id. Thiếu
     * actor hoặc actor không thuộc Merchant nào thì trả rỗng để caller
     * fail-closed, không đọc Product chỉ bằng id.
     */
    private Optional<String> actorMerchantId() {
        try {
            CurrentActorContext actor = actorProvider.current();
            if (actor == null || isNullOrBlank(actor.merchantId())) {
                return Optional.empty();
            }
            return Optional.of(actor.merchantId().trim());
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * Lớp phòng thủ thứ hai cho tìm kiếm: khi request có actor đã xác minh,
     * Merchant của actor phải khớp merchantId yêu cầu. Caller nội bộ không
     * có actor vẫn bị giới hạn bởi truy vấn đã lọc Merchant và tự chịu trách
     * nhiệm phân quyền nhánh của mình.
     */
    private void requireActorMerchantMatches(String merchantId) {
        actorMerchantId().ifPresent(actorMerchant -> {
            if (!actorMerchant.equals(merchantId.trim())) {
                throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
        });
    }

    // --- Hàm phụ trợ: ánh xạ projection ---

    /** Category duy nhất theo Product; Product có 0 hoặc nhiều Category bị loại. */
    private Map<String, String> singleCategoryIdByProductId(Collection<String> productIds) {
        Map<String, Set<String>> categoryIdsByProductId = productCategoryQueryApi
                .getByProductIds(List.copyOf(productIds)).stream()
                .collect(Collectors.groupingBy(ProductCategoryDto::productId,
                        Collectors.mapping(ProductCategoryDto::categoryId, Collectors.toSet())));
        Map<String, String> result = new HashMap<>();
        categoryIdsByProductId.forEach((productId, categoryIds) -> {
            if (categoryIds.size() == 1) {
                result.put(productId, categoryIds.iterator().next());
            }
        });
        return result;
    }

    /** Chuẩn hóa trạng thái về tập đóng; trạng thái lạ coi như projection chưa đủ. */
    private String normalizeStatus(String status) {
        if (isNullOrBlank(status)) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        return "ACTIVE".equals(normalized) || "INACTIVE".equals(normalized) ? normalized : null;
    }

    /**
     * Tạo DTO khi đủ dữ liệu thật, ngược lại trả rỗng. Không điền giá trị
     * mặc định cho Category, cờ tồn kho hay trạng thái.
     */
    private Optional<ProductSummaryDto> toSummaryDto(
            Product product, MerchantProductAssignment assignment, String categoryId) {
        String status = normalizeStatus(product.getStatus());
        if (assignment == null || assignment.getTrackInventory() == null
                || isNullOrBlank(categoryId) || status == null
                || isNullOrBlank(product.getName()) || isNullOrBlank(product.getUnitCode())) {
            return Optional.empty();
        }
        return Optional.of(new ProductSummaryDto(
                product.getProductId(),
                assignment.getMerchantId(),
                null,
                categoryId,
                product.getName(),
                assignment.getSku(),
                product.getUnitCode(),
                assignment.getTrackInventory(),
                status,
                assignment.getSourceProductId(),
                product.getProductKind(),
                product.getVatClassification()));
    }

    /** Ánh xạ một lô Product trong phạm vi một Merchant, loại projection chưa đủ. */
    private Map<String, ProductSummaryDto> toSummaryDtos(
            String merchantId, Collection<Product> products) {
        if (products.isEmpty()) {
            return Map.of();
        }
        List<String> productIds = products.stream().map(Product::getProductId).toList();
        Map<String, MerchantProductAssignment> assignmentByProductId = assignmentRepository
                .findByProductIdIn(productIds).stream()
                .filter(assignment -> merchantId.equals(assignment.getMerchantId()))
                .collect(Collectors.toMap(MerchantProductAssignment::getProductId,
                        assignment -> assignment, (first, second) -> first));
        Map<String, String> categoryIdByProductId = singleCategoryIdByProductId(productIds);
        Map<String, ProductSummaryDto> result = new HashMap<>();
        for (Product product : products) {
            toSummaryDto(product,
                    assignmentByProductId.get(product.getProductId()),
                    categoryIdByProductId.get(product.getProductId()))
                    .ifPresent(dto -> result.put(dto.productId(), dto));
        }
        return result;
    }

    // --- Nghiệp vụ chính ---

    @Override
    public Optional<ProductSummaryDto> getProductSummary(String merchantId, String productId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(productId)) {
            return Optional.empty();
        }
        return productRepository.findByProductId(productId.trim())
                .flatMap(product -> Optional.ofNullable(
                        toSummaryDtos(merchantId.trim(), List.of(product)).get(product.getProductId())));
    }

    @Override
    public Optional<ProductSummaryDto> getProductSummaryById(String productId) {
        if (isNullOrBlank(productId)) {
            return Optional.empty();
        }
        return actorMerchantId().flatMap(merchantId -> getProductSummary(merchantId, productId));
    }

    @Override
    public Map<String, ProductSummaryDto> getProductSummariesByIds(Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<String> ids = productIds.stream()
                .filter(id -> !isNullOrBlank(id)).map(String::trim).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return actorMerchantId()
                .map(merchantId -> toSummaryDtos(merchantId, productRepository.findAllById(ids)))
                .orElseGet(Map::of);
    }

    @Override
    public boolean existsProduct(String merchantId, String productId) {
        return !isNullOrBlank(merchantId)
                && !isNullOrBlank(productId)
                && assignmentRepository.existsByMerchantIdAndProductId(
                        merchantId.trim(), productId.trim());
    }

    @Override
    public Page<ProductSummaryDto> searchProductsForPricing(
            String merchantId,
            String storeId,
            String scope,
            String categoryId,
            String status,
            String keyword,
            Pageable pageable) {
        // PRD F2: lọc ownership Merchant thật trong truy vấn trước count/page,
        // áp dụng bộ lọc đúng một Category, escape ký tự LIKE, kiểm tra trạng
        // thái và chuẩn hóa phân trang/sắp xếp. Catalog thuộc phạm vi Merchant
        // nên storeId không thu hẹp kết quả, nhưng scope STORE thiếu storeId
        // là lỗi của client; caller đã xác minh quyền tại Store.
        if (isNullOrBlank(merchantId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalizedScope = isNullOrBlank(scope) ? null : scope.trim().toUpperCase(Locale.ROOT);
        if (normalizedScope != null && !Set.of(
                "MERCHANT", "MERCHANT_WIDE", "STORE", "STORE_SPECIFIC", "GROUP").contains(normalizedScope)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (normalizedScope != null && normalizedScope.startsWith("STORE") && isNullOrBlank(storeId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        requireActorMerchantMatches(merchantId);
        String normalizedCategoryId = isNullOrBlank(categoryId) ? null : categoryId.trim();
        if (normalizedCategoryId != null) {
            categoryQueryApi.validateCategoryAccess(normalizedCategoryId, merchantId.trim());
        }
        ProductCatalogPolicy.NativePageable nativePageable =
                ProductCatalogPolicy.normalizeNativePageable(pageable);
        Page<Product> page = productRepository.searchProductsForMerchant(
                merchantId.trim(),
                normalizedCategoryId,
                ProductCatalogPolicy.normalizeKeyword(keyword),
                ProductCatalogPolicy.normalizeStatusFilter(status),
                nativePageable.sortField(),
                nativePageable.sortDirection(),
                nativePageable.pageable());
        Map<String, ProductSummaryDto> summaries = toSummaryDtos(merchantId.trim(), page.getContent());
        return page.map(product -> Optional.ofNullable(summaries.get(product.getProductId()))
                .orElseThrow(() -> new BusinessException(
                        "PRODUCT_PROJECTION_INCOMPLETE", HttpStatus.CONFLICT)));
    }
}
