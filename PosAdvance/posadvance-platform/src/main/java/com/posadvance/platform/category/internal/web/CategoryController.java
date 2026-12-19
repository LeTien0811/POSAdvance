package com.posadvance.platform.category.internal.web;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.SystemCategoryApi;
import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.MerchantCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.MerchantCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.CategoryReplacementPreview;
import com.posadvance.platform.category.api.dto.CategoryReplacementRequest;
import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.ManagerCategoryMerchantRequest;
import com.posadvance.platform.category.api.dto.MerchantCategoryDto;
import com.posadvance.platform.category.api.dto.SystemCategoryResponse;
import com.posadvance.platform.category.api.dto.SystemCategoryStatusRequest;
import com.posadvance.platform.category.api.dto.SystemCategoryUpsertRequest;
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
    private final MerchantCategoryAssignmentWriteApi merchantCategoryWriteApi;

    @GetMapping
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<Page<CategoryResponse>>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "sortOrder,asc") String sort) {
        int validSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(Math.max(0, page), validSize, parseCategorySort(sort));
        return ResponseEntity.ok(ApiResponse.ok(categoryQueryApi.searchForMerchant(keyword, pageable)));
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

    @GetMapping("/{categoryId}")
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> detail(@PathVariable String categoryId) {
        return ResponseEntity.ok(ApiResponse.ok(categoryQueryApi.detail(categoryId)));
    }

    @PostMapping
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_CREATE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<CategoryResponse>> create(
            @RequestBody ManagerCategoryMerchantRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(categoryWriteApi.createCategory(request)));
    }

    @PutMapping("/{categoryId}")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryResponse>> update(
            @PathVariable String categoryId,
            @RequestBody ManagerCategoryMerchantRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(categoryWriteApi.updateCategory(request, categoryId)));
    }

    @PatchMapping("/{categoryId}/inactive")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<Void>> inActive(@PathVariable String categoryId) {
        categoryWriteApi.inActiveCategory(categoryId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @PatchMapping("/{categoryId}/active")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<Void>> active(@PathVariable String categoryId) {
        categoryWriteApi.activeCategory(categoryId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/{categoryId}/replacement-preview")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<CategoryReplacementPreview>> replacementPreview(
            @PathVariable String categoryId) {
        return ResponseEntity.ok(ApiResponse.ok(categoryWriteApi.previewReplacement(categoryId)));
    }

    @PostMapping("/{categoryId}/replace-and-inactivate")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<Integer>> replaceAndInactivate(
            @PathVariable String categoryId,
            @RequestBody CategoryReplacementRequest request) {
        int moved = categoryWriteApi.replaceAndInactivate(
                categoryId, request == null ? null : request.replacementCategoryId());
        return ResponseEntity.ok(ApiResponse.ok(moved));
    }

    @PostMapping("/{categoryId}/use-initial")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_ADOPTION,CATEGORY_MANAGEMENT", resourceType = "CATEGORY", resourceIdParam = "categoryId")
    public ResponseEntity<ApiResponse<Void>> useInitialCategory(@PathVariable String categoryId) {
        categoryWriteApi.useInitialCategory(categoryId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/merchant-assignments")
    @RequirePermission(action = "CATEGORY_READ,CATEGORY_MANAGE,CATEGORY_CATALOG,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<List<MerchantCategoryDto>>> getMerchantAssignments(
            @RequestParam String merchantId) {
        return ResponseEntity.ok(ApiResponse.ok(merchantCategoryQueryApi.getByMerchant(merchantId)));
    }

    @PostMapping("/merchant-assignments")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_ADOPTION,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<MerchantCategoryDto>> createMerchantAssignment(
            @RequestParam String merchantId,
            @RequestParam String categoryId) {
        return ResponseEntity.ok(ApiResponse.ok(merchantCategoryWriteApi.createMerchantAssignment(merchantId, categoryId)));
    }

    @PutMapping("/merchant-assignments")
    @RequirePermission(action = "CATEGORY_MANAGE,CATEGORY_ADOPTION,CATEGORY_MANAGEMENT", resourceType = "CATEGORY")
    public ResponseEntity<ApiResponse<MerchantCategoryDto>> updateMerchantAssignment(
            @RequestBody MerchantCategoryDto request) {
        return ResponseEntity.ok(ApiResponse.ok(merchantCategoryWriteApi.updateMerchantAssignment(request)));
    }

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
