package com.posadvance.platform.price.internal.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Bounded, stable pagination for price read endpoints.
 * Page is clamped to >= 0 and size to [1, 100] so invalid client input
 * cannot produce an unbounded query or a 500 from PageRequest.of.
 * Sort fields are allowlisted; a unique tie-breaker keeps page boundaries
 * deterministic when the primary sort key ties.
 */
public final class PricePageables {

    public static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> PRODUCT_SORT_FIELDS =
            Set.of("name", "sku", "barcode", "status", "createdAt", "updatedAt", "productId");

    private PricePageables() {
    }

    public static Pageable of(int page, int size, Sort sort) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
        return PageRequest.of(safePage, safeSize, sort == null ? Sort.unsorted() : sort);
    }

    /** Stable default for price entities that carry createdAt + id. */
    public static Pageable recentFirst(int page, int size) {
        return of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
    }

    /**
     * Sort lịch sử audit: entity audit (PromotionChangeAudit,
     * PricingChangeAudit) khóa chính là auditId, không có property
     * "id" — dùng recentFirst ở đây sẽ 500 PropertyReferenceException.
     */
    public static Sort auditSort() {
        return Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("auditId"));
    }

    /** Phân trang lịch sử audit, mới nhất trước, auditId phá hòa. */
    public static Pageable auditRecentFirst(int page, int size) {
        return of(page, size, auditSort());
    }

    /**
     * Giữ page/size của caller (đã giới hạn an toàn) nhưng ép sort cố
     * định của luồng đọc: sort caller khai không được lọt xuống entity
     * không có property đó (vd "id" trên entity audit khóa auditId).
     */
    public static Pageable fixedSort(Pageable pageable, Sort sort) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20, sort == null ? Sort.unsorted() : sort);
        }
        return of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    /** Stable ordering by primary key only, for entities without createdAt. */
    public static Pageable byId(int page, int size) {
        return of(page, size, Sort.by("id"));
    }

    /**
     * Product-catalog sort for pricing matrix/list views. Unknown fields or
     * directions fall back to name ascending instead of leaking an arbitrary
     * property path into the product query; productId breaks ties.
     */
    public static Pageable productSort(int page, int size, String sortBy, String sortDirection) {
        String field = sortBy != null && PRODUCT_SORT_FIELDS.contains(sortBy) ? sortBy : "name";
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDirection)
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(direction, field);
        if (!"productId".equals(field)) {
            sort = sort.and(Sort.by("productId"));
        }
        return of(page, size, sort);
    }

    /** Normalize a caller-supplied pageable (service entry points). */
    public static Pageable normalize(Pageable pageable, Sort defaultSort) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20, defaultSort == null ? Sort.unsorted() : defaultSort);
        }
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort()
                : (defaultSort == null ? Sort.unsorted() : defaultSort);
        return of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
