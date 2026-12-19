package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.util.Locale;
import java.util.Set;

/**
 * Shared catalog input contract for Product read/write paths (PRD-03).
 * Status is a closed set in source (ACTIVE/INACTIVE, Product entity default
 * and ProductWriteApiImpl transitions); unknown status is a client error
 * (400 BAD_FIELD), consistent with the Owner-accepted invalid-sort behavior,
 * instead of a silently empty page. Keyword is matched literally.
 */
final class ProductCatalogPolicy {

    static final int MAX_PAGE_SIZE = 100;
    static final int DEFAULT_PAGE_SIZE = 20;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "name", "sku", "barcode", "status", "unitCode",
            "createdAt", "updatedAt", "productId");

    private ProductCatalogPolicy() {
    }

    static String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return escapeLikePattern(keyword.trim().toLowerCase(Locale.ROOT));
    }

    static String escapeLikePattern(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Null/blank means "no status filter" on reads; default ACTIVE on writes. */
    static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return requireKnownStatus(status);
    }

    static String normalizeStatusForWrite(String status, String fallback) {
        if (status == null || status.isBlank()) {
            return fallback;
        }
        return requireKnownStatus(status);
    }

    private static String requireKnownStatus(String status) {
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    /**
     * Stable page/total: size clamped [1,100], page floored at 0, caller sort
     * restricted to real Product properties (invalid sort is 400, never a JPA
     * property error), always tie-broken by unique productId.
     */
    static Pageable normalizePageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, DEFAULT_PAGE_SIZE, defaultSort());
        }
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : defaultSort();
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
            }
        }
        boolean hasTieBreak = sort.stream()
                .anyMatch(order -> "productId".equals(order.getProperty()));
        if (!hasTieBreak) {
            sort = sort.and(Sort.by("productId"));
        }
        int page = Math.max(0, pageable.getPageNumber());
        int size = Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
        return PageRequest.of(page, size, sort);
    }

    private static Sort defaultSort() {
        return Sort.by("name").ascending().and(Sort.by("productId"));
    }

    /**
     * Phân trang cho native query catalog: Sort của Pageable KHÔNG được
     * truyền xuống repository, vì Spring Data append tên thuộc tính
     * Java vào ORDER BY của native SQL (vd {@code p.productId}) và
     * PostgreSQL báo cột không tồn tại (UAT 2026-12-20, ma trận giá
     * 500). Trường/chiều sắp xếp đầu tiên đã qua allowlist ở
     * {@link #normalizePageable} được tách thành tham số tường minh
     * để SQL tự map sang cột thật (product_id, mpa.sku, barcode của
     * dòng quy đổi base, base_uom_code, created_at...), kèm tie-break
     * p.product_id trong SQL. Pageable trả về không còn Sort.
     */
    record NativePageable(Pageable pageable, String sortField, String sortDirection) {
    }

    static NativePageable normalizeNativePageable(Pageable pageable) {
        Pageable normalized = normalizePageable(pageable);
        Sort.Order first = normalized.getSort().iterator().next();
        return new NativePageable(
                PageRequest.of(normalized.getPageNumber(), normalized.getPageSize()),
                first.getProperty(),
                first.getDirection().name());
    }
}
