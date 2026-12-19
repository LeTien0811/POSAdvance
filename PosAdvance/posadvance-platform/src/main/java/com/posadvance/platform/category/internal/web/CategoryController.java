package com.posadvance.platform.category.internal.web;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.SystemCategoryApi;
import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.MerchantCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.CategoryCopyCustomizeRequest;
import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategoryStatusRequest;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.api.dto.MerchantCategoryDto;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryReplacementResult;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.dto.SystemCategoryStatusRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryUpsertRequest;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryQueryApi categoryQueryApi;
    private final SystemCategoryApi systemCategoryApi;
    private final CategoryWriteApi categoryWriteApi;
    private final MerchantCategoryAssignmentQueryApi merchantCategoryQueryApi;

    // Danh sách Customer theo ma trận WorkingContext (Commit 4/7, 2c,
    // mục 4.2/4.3): cấp đang chọn lấy từ header X-Context-Type/Id của
    // tab (không suy từ cấp thành viên gốc: GROUP_OWNER xuống Chuỗi/
    // Điểm vẫn mang membershipScope GROUP). GROUP chỉ đọc + lọc
    // Merchant con thuộc Group qua merchantId (tab SYSTEM chưa chọn
    // con productCount null, tab MERCHANT chưa chọn 400), MERCHANT
    // ghi, STORE chỉ đọc. source là SYSTEM|MERCHANT; lọc context
    // trước phân trang ở service.
    @GetMapping
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<Page<CategoryResponse>>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "sortOrder,asc") String sort,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        int validSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(Math.max(0, page), validSize, parseCategorySort(sort));
        return ResponseEntity.ok(ApiResponse.ok(
                categoryQueryApi.search(keyword, status, source, merchantId, pageable,
                        contextType, contextId)));
    }

    // Quản trị Category SYSTEM (Commit 3/7, 2b): bắt buộc actor miền
    // SYSTEM (service chốt lại) + SYSTEM_CATEGORY_READ/MANAGE song song
    // SYSTEM_CATEGORY_MANAGEMENT qua UAT. Customer đọc SYSTEM qua
    // GET /api/v1/categories theo WorkingContext, không qua đường này.
    @GetMapping("/system")
    @RequirePermission(action = "SYSTEM_CATEGORY_READ,SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY")
    public ResponseEntity<ApiResponse<Page<SystemCategoryResponse>>> searchSystemCategory(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "sortOrder,asc") String sort) {
        int validSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(Math.max(0, page), validSize, parseCategorySort(sort));
        return ResponseEntity.ok(ApiResponse.ok(
                systemCategoryApi.search(keyword, status, pageable)));
    }

    @GetMapping("/system/{categoryId}")
    @RequirePermission(action = "SYSTEM_CATEGORY_READ,SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<SystemCategoryResponse>> systemCategoryDetail(
            @PathVariable String categoryId) {
        return ResponseEntity.ok(ApiResponse.ok(systemCategoryApi.detail(categoryId)));
    }

    @PostMapping("/system")
    @RequirePermission(action = "SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY")
    public ResponseEntity<ApiResponse<SystemCategoryResponse>> createSystemCategory(
            @RequestBody SystemCategoryUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(systemCategoryApi.create(request)));
    }

    @PutMapping("/system/{categoryId}")
    @RequirePermission(action = "SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<SystemCategoryResponse>> updateSystemCategory(
            @PathVariable String categoryId,
            @RequestBody SystemCategoryUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                systemCategoryApi.update(categoryId, request)));
    }

    @PatchMapping("/system/{categoryId}/status")
    @RequirePermission(action = "SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<SystemCategoryResponse>> changeSystemCategoryStatus(
            @PathVariable String categoryId,
            @RequestBody SystemCategoryStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                systemCategoryApi.changeStatus(categoryId, request)));
    }

    // Phase 1: preview breakdown + ngưng kèm thay thế danh mục hệ
    // thống; đích phải là danh mục hệ thống ACTIVE, reason và
    // expectedVersion bắt buộc, service chốt actor SYSTEM fail-closed.
    @GetMapping("/system/{categoryId}/replacement-preview")
    @RequirePermission(action = "SYSTEM_CATEGORY_READ,SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<SystemCategoryReplacementPreview>> systemReplacementPreview(
            @PathVariable String categoryId) {
        return ResponseEntity.ok(ApiResponse.ok(
                systemCategoryApi.previewReplacement(categoryId)));
    }

    @PostMapping("/system/{categoryId}/replace-and-inactivate")
    @RequirePermission(action = "SYSTEM_CATEGORY_MANAGE,SYSTEM_CATEGORY_MANAGEMENT", resourceType = "SYSTEM_CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<SystemCategoryReplacementResult>> replaceSystemCategory(
            @PathVariable String categoryId,
            @RequestBody SystemCategoryReplacementRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                systemCategoryApi.replaceAndInactivate(categoryId, request)));
    }

    @GetMapping("/{categoryId}")
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> detail(
            @PathVariable String categoryId,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryQueryApi.detail(categoryId, merchantId, contextType, contextId)));
    }

    @PostMapping
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_CREATE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<CategoryResponse>> create(
            @RequestBody ManagerCategoryMerchantRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.createCategory(request, contextType, contextId)));
    }

    @PutMapping("/{categoryId}")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> update(
            @PathVariable String categoryId,
            @RequestBody ManagerCategoryMerchantRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.updateCategory(request, categoryId, contextType, contextId)));
    }

    // Kích hoạt/ngưng Category riêng: expectedVersion bắt buộc (thiếu
    // 400, lệch 409), reason tùy chọn tối đa 500 (mục 4.4).
    @PatchMapping("/{categoryId}/status")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_DELETE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> changeStatus(
            @PathVariable String categoryId,
            @RequestBody CategoryStatusRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.changeStatus(categoryId, request, contextType, contextId)));
    }

    @PatchMapping("/{categoryId}/inactive")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_DELETE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> inActive(
            @PathVariable String categoryId,
            @RequestBody(required = false) CategoryStatusRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.inActiveCategory(categoryId, request, contextType, contextId)));
    }

    @PatchMapping("/{categoryId}/active")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_DELETE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> active(
            @PathVariable String categoryId,
            @RequestBody(required = false) CategoryStatusRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.activeCategory(categoryId, request, contextType, contextId)));
    }

    // Phương án C copy-on-customize (mục 4.1): thay adopt/use-initial
    // đã gỡ. Nguồn SYSTEM ACTIVE, mã bản sao không SYS_, chỉ chuyển
    // productIds được chọn sau khử trùng.
    @PostMapping("/{categoryId}/copy-customize")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_CREATE,CATEGORY_ADOPTION,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> copyCustomize(
            @PathVariable String categoryId,
            @RequestBody CategoryCopyCustomizeRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.copyCustomize(categoryId, request, contextType, contextId)));
    }

    @GetMapping("/{categoryId}/replacement-preview")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_DELETE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryReplacementPreview>> replacementPreview(
            @PathVariable String categoryId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                categoryWriteApi.previewReplacement(categoryId, contextType, contextId)));
    }

    @PostMapping("/{categoryId}/replace-and-inactivate")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_UPDATE,CATEGORY_DELETE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<Integer>> replaceAndInactivate(
            @PathVariable String categoryId,
            @RequestBody CategoryReplacementRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        int moved = categoryWriteApi.replaceAndInactivate(categoryId, request, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(moved));
    }

    @GetMapping("/merchant-assignments")
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<List<MerchantCategoryDto>>> getMerchantAssignments(
            @RequestParam String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                merchantCategoryQueryApi.getByMerchant(merchantId, contextType, contextId)));
    }

    // Commit 4/7 (2c): POST/PUT /merchant-assignments và
    // /{id}/use-initial đã gỡ dứt điểm ở Backend (mô hình adopt chấm
    // dứt, thay bằng copy-customize); FE thay caller ở Commit 6. GET
    // assignments giữ lại và ép phạm vi actor ở service.

    // LOCAL-CAT-01: Category sort allowlist. ManagePage.parseSort only allows
    // joinedAt/effectiveFrom/effectiveTo, none of which exist on Category, so it
    // must not be used for these endpoints. Fields below are real Category
    // entity properties also exposed by CategoryResponse/SystemCategoryResponse.
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "sortOrder", "name", "code", "status", "activityCode",
            "createdAt", "updatedAt", "categoryId");

    private static Sort parseCategorySort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.ASC, "sortOrder")
                    .and(Sort.by(Sort.Direction.ASC, "categoryId"));
        }
        String[] parts = sort.split(",", -1);
        if (parts.length > 2) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String field = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            String rawDirection = parts[1].trim();
            if ("desc".equalsIgnoreCase(rawDirection)) {
                direction = Sort.Direction.DESC;
            } else if (!"asc".equalsIgnoreCase(rawDirection)) {
                throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
            }
        }
        Sort primary = Sort.by(direction, field);
        // Stable pagination when the primary field ties (sortOrder defaults to 0).
        return "categoryId".equals(field)
                ? primary
                : primary.and(Sort.by(Sort.Direction.ASC, "categoryId"));
    }
}
