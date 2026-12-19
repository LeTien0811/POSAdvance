package com.posadvance.platform.media.internal.port;

/**
 * Port lưu trữ media của module media (Đợt 2 Commit 1b). Domain/service
 * không import chi tiết Cloudinary; adapter Signed REST và Noop
 * fail-closed cùng implement port này. Không thêm SDK.
 */
public interface MediaStoragePort {

    StoredMediaResult uploadImage(MediaUploadCommand command);

    /**
     * @param publicId    đã sinh ở TX1, adapter phải upload đúng giá trị này
     * @param content     nội dung file đã validate magic bytes/header
     * @param mimeType    từ magic bytes
     * @param overwrite   chỉ true khi thu hồi dòng UPLOADING treo
     * @param correlationId truy vết log, không chứa secret
     */
    record MediaUploadCommand(
            String publicId,
            byte[] content,
            String mimeType,
            boolean overwrite,
            String correlationId) {
    }

    record StoredMediaResult(
            String publicId,
            String secureUrl,
            String format,
            long bytes,
            int width,
            int height) {
    }
}
