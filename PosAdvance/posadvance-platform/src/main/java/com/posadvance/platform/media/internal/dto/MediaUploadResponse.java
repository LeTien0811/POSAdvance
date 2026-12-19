package com.posadvance.platform.media.internal.dto;

/**
 * Response upload ảnh sản phẩm trong wrapper ApiResponse. Không trả
 * merchantId, actor hay chi tiết provider nội bộ. Upload mới 201,
 * replay idempotency 200 với replayed=true.
 */
public record MediaUploadResponse(
        String publicId,
        String secureUrl,
        String mimeType,
        long bytes,
        int width,
        int height,
        String status,
        boolean replayed) {
}
