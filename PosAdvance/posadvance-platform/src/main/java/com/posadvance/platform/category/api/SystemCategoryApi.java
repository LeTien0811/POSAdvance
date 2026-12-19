package com.posadvance.platform.category.api;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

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
}
