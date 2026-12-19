package com.posadvance.platform.category.api;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.posadvance.platform.category.api.dto.SystemCategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementResult;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.dto.SystemCategoryStatusRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryUpsertRequest;

/**
 * Quản trị Category SYSTEM cho System Portal (Commit 3/7, 2b Category
 * đợt 1, mục 4/6.3 kế hoạch). Mọi method bắt buộc actor miền SYSTEM
 * (membershipDomain SYSTEM đã xác minh ở provider) kèm permission
 * SYSTEM_CATEGORY_READ/MANAGE song song SYSTEM_CATEGORY_MANAGEMENT ở
 * tầng controller; service chốt lại actor SYSTEM fail-closed.
 *
 * <p>Không xem/sửa Category riêng của Merchant: id của Category riêng
 * trả 404 CATEGORY_NOT_FOUND như không tồn tại (anti-enumeration).
 * Mọi mutation ghi category_change_audit cùng transaction.</p>
 */
public interface SystemCategoryApi {

    /** Danh sách SYSTEM (ACTIVE + INACTIVE), tìm kiếm literal locate(). */
    Page<SystemCategoryResponse> search(String keyword, String status, Pageable pageable);

    /** Chi tiết một Category SYSTEM; Category riêng trả 404. */
    SystemCategoryResponse detail(String categoryId);

    /** Tạo mới: mã bắt buộc SYS_, trùng mã (kể cả race) trả 409. */
    SystemCategoryResponse create(SystemCategoryUpsertRequest request);

    /** Sửa metadata: mã bất biến, expectedVersion bắt buộc. */
    SystemCategoryResponse update(String categoryId, SystemCategoryUpsertRequest request);

    /**
     * Kích hoạt/ngưng: reason bắt buộc 1..500 sau trim,
     * expectedVersion bắt buộc. Ngưng còn phụ thuộc ACTIVE/PUBLISHED
     * bị chặn 409 kèm breakdown số tổng hợp, không lộ tenant.
     */
    SystemCategoryResponse changeStatus(String categoryId, SystemCategoryStatusRequest request);

    /**
     * Breakdown phụ thuộc toàn hệ thống trước khi ngưng kèm thay thế;
     * chỉ số tổng hợp, không lộ tenant. Danh mục riêng trả 404.
     */
    SystemCategoryReplacementPreview previewReplacement(String categoryId);

    /**
     * Ngưng kèm thay thế (Phase 1): chuyển toàn bộ phụ thuộc (Product
     * ACTIVE + INACTIVE gồm qua initial_product, mọi ProductTemplate)
     * sang danh mục hệ thống ACTIVE đích rồi ngưng nguồn, cùng một
     * transaction, khóa Category tăng dần trước Product/assignment/
     * template, reason + expectedVersion bắt buộc, audit
     * REPLACE_AND_INACTIVATE. Đích là danh mục riêng trả 404 như không
     * tồn tại; còn phụ thuộc mà không chọn đích trả 400
     * CATEGORY_REPLACEMENT_REQUIRED.
     */
    SystemCategoryReplacementResult replaceAndInactivate(
            String categoryId, SystemCategoryReplacementRequest request);
}
