package com.posadvance.platform.price.internal.controller;

import java.time.Instant;
import java.time.LocalDateTime;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.PromotionActionRequest;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.api.dto.response.PromotionHistoryResponse;
import com.posadvance.platform.price.api.dto.response.PromotionResponse;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.service.PricePageables;
import com.posadvance.platform.price.internal.service.PromotionService;

import lombok.RequiredArgsConstructor;

/**
 * API quản trị chương trình khuyến mãi theo WorkingContext (Đợt 5
 * Commit 2b), mở rộng controller hiện hữu
 * {@code /api/v1/catalog/prices/promotions}. Header
 * X-Context-Type/Id là nguồn sự thật duy nhất về tenant: Hệ Thống
 * Kinh Doanh chỉ đọc lọc Chuỗi con qua tham số merchantId, Chuỗi
 * Kinh Doanh quản trị, Điểm Kinh Doanh chỉ đọc chương trình áp cho
 * chính mình. Ghi ngoài Chuỗi 403, Chuỗi anh em/Điểm ngoài Chuỗi
 * 404 ở service.
 *
 * <p>Mã quyền RequirePermission (ANY, khớp guard FE Commit 3 và
 * kiểm tra lại ở service): đọc PROMOTION_MANAGE/PROMOTION_READ/
 * PROMOTION_CATALOG; tạo PROMOTION_MANAGE/PROMOTION_CREATE/
 * PROMOTION_MANAGEMENT; sửa/publish/cancel/clone PROMOTION_MANAGE/
 * PROMOTION_UPDATE/PROMOTION_MANAGEMENT; xóa nháp
 * PROMOTION_MANAGE/PROMOTION_DELETE/PROMOTION_MANAGEMENT.</p>
 */
@RestController
@RequestMapping("/api/v1/catalog/prices/promotions")
@RequiredArgsConstructor
public class PromotionController {

    private final PromotionService promotionService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_CREATE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<PromotionResponse>> createPromotion(
            @Valid @RequestBody PromotionRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.createPromotion(request, contextType, contextId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo chương trình khuyến mãi thành công"));
    }

    @PutMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_UPDATE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> updatePromotion(
            @PathVariable String id,
            @Valid @RequestBody PromotionRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.updatePromotion(id, request, contextType, contextId);
        return ResponseEntity.ok(
                ApiResponse.ok(response, "Cập nhật chương trình khuyến mãi thành công"));
    }

    /** Xuất bản DRAFT; body {expectedVersion bắt buộc, reason tùy chọn}. */
    @PostMapping("/{id}/publish")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_UPDATE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> publishPromotion(
            @PathVariable String id,
            @Valid @RequestBody(required = false) PromotionActionRequest action,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.publishPromotion(id, action, contextType, contextId);
        return ResponseEntity.ok(
                ApiResponse.ok(response, "Xuất bản chương trình khuyến mãi thành công"));
    }

    /** Hủy chương trình; body {expectedVersion, reason 1..500 bắt buộc}. */
    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_UPDATE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> cancelPromotion(
            @PathVariable String id,
            @Valid @RequestBody(required = false) PromotionActionRequest action,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.cancelPromotion(id, action, contextType, contextId);
        return ResponseEntity.ok(
                ApiResponse.ok(response, "Hủy chương trình khuyến mãi thành công"));
    }

    /** Nhân bản thành DRAFT mới; body {expectedVersion, reason?, name?}. */
    @PostMapping("/{id}/clone")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_UPDATE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> clonePromotion(
            @PathVariable String id,
            @Valid @RequestBody(required = false) PromotionActionRequest action,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.clonePromotion(id, action, contextType, contextId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                response, "Nhân bản chương trình khuyến mãi thành bản nháp thành công"));
    }

    /** Xóa cứng bản nháp DRAFT; expectedVersion bắt buộc trên query. */
    @DeleteMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + ",PROMOTION_DELETE," + CatalogPermissions.PROMOTION_MANAGEMENT,
            resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> deleteDraftPromotion(
            @PathVariable String id,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response = promotionService.deleteDraftPromotion(
                id, expectedVersion, reason, contextType, contextId);
        return ResponseEntity.ok(
                ApiResponse.ok(response, "Xóa bản nháp chương trình khuyến mãi thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + "," + CatalogPermissions.PROMOTION_READ + "," + CatalogPermissions.PROMOTION_CATALOG,
            resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<PromotionResponse>> getPromotionById(
            @PathVariable String id,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        PromotionResponse response =
                promotionService.getPromotionById(id, merchantId, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(
                response, "Lấy thông tin chương trình khuyến mãi thành công"));
    }

    /** Lịch sử thay đổi (audit) của chương trình, mới nhất trước. */
    @GetMapping("/{id}/history")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + "," + CatalogPermissions.PROMOTION_READ + "," + CatalogPermissions.PROMOTION_CATALOG,
            resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<Page<PromotionHistoryResponse>>> getPromotionHistory(
            @PathVariable String id,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        Pageable pageable = PricePageables.auditRecentFirst(page, size);
        Page<PromotionHistoryResponse> results = promotionService.getPromotionHistory(
                id, merchantId, pageable, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(
                results, "Lấy lịch sử chương trình khuyến mãi thành công"));
    }

    /**
     * Danh sách theo WorkingContext: keyword tìm literal, lọc
     * status/scopeType/storeId (Điểm áp dụng)/khoảng thời gian
     * chồng lấn [from, to) giờ tường Asia/Ho_Chi_Minh trước phân
     * trang. merchantId chỉ là bộ lọc Chuỗi con khi ở Hệ Thống.
     */
    @GetMapping
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGE + "," + CatalogPermissions.PROMOTION_READ + "," + CatalogPermissions.PROMOTION_CATALOG,
            resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<Page<PromotionResponse>>> searchPromotions(
            @RequestParam(required = false) PromotionStatus status,
            @RequestParam(required = false) PromotionScopeType scopeType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false)
                    String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false)
                    String contextId) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        Instant fromTime = Promotion.toInstant(from);
        Instant toTime = Promotion.toInstant(to);
        Page<PromotionResponse> results = promotionService.searchPromotions(
                status, scopeType, keyword, storeId, fromTime, toTime,
                merchantId, pageable, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(
                results, "Lấy danh sách chương trình khuyến mãi thành công"));
    }
}
