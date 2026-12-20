/**
 * Điểm vào duy nhất của thư viện dùng chung giữa System Portal và
 * Merchant Portal. Thư viện không phụ thuộc feature nội bộ của Portal nào.
 */
export * from './theme/portal-theme';
export * from './state/portal-state.component';
export * from './pagination/page-request';
export * from './http/api-error';
export * from './availability/ai-availability';
// Media Dot 2 Commit 2: uploader + thumbnail dung chung hai portal.
export * from './media/image-uploader.component';
export * from './media/product-image-thumbnail';
// Goi y ma danh muc + ma nganh mau dung chung hai portal.
export * from './category/category-form-suggestions';
export * from './http/machine-problem';
