package com.posadvance.platform.media.internal.web;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.media.internal.dto.MediaUploadResponse;
import com.posadvance.platform.media.internal.service.MediaUploadService;
import com.posadvance.platform.media.internal.service.MediaUploadService.UploadResult;

import lombok.RequiredArgsConstructor;

/**
 * Hai endpoint upload ảnh sản phẩm tách miền (mục 4.2 kế hoạch).
 * Request multipart/form-data một part file tên "file" (tiền lệ
 * ReturnEvidenceController), header Idempotency-Key tùy chọn, FE
 * uploader luôn gửi. Backend enforce quyền + context, FE ẩn nút
 * không thay thế.
 */
@RestController
@RequiredArgsConstructor
public class MediaUploadController {

    private final MediaUploadService uploadService;

    @PostMapping(value = "/api/v1/system/media/product-images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission(action = "SYSTEM_PRODUCT_MANAGE", resourceType = "SYSTEM_PRODUCT")
    public ResponseEntity<ApiResponse<MediaUploadResponse>> uploadSystemImage(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey) {
        UploadResult result = uploadService.uploadSystemImage(file, idempotencyKey);
        return ResponseEntity.status(result.status())
                .body(ApiResponse.ok(result.response(), "Upload ảnh thành công"));
    }

    @PostMapping(value = "/api/v1/media/product-images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission(
            action = "PRODUCT_MANAGE,PRODUCT_MANAGEMENT,PRODUCT_CREATE,PRODUCT_UPDATE",
            resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<MediaUploadResponse>> uploadMerchantImage(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey) {
        UploadResult result = uploadService.uploadMerchantImage(file, idempotencyKey);
        return ResponseEntity.status(result.status())
                .body(ApiResponse.ok(result.response(), "Upload ảnh thành công"));
    }
}
