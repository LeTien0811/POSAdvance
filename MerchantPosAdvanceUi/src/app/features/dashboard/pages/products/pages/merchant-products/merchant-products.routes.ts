import { Routes } from '@angular/router';
import { MerchantProductsPage } from './merchant-products.page';

/**
 * Route sản phẩm Merchant Portal (Đợt 3B Commit 4), tách khỏi
 * app.routes.ts. Ba trang sidebar dùng chung component, khóa chế độ
 * bằng route data merchantProductMode. Guard quyền/menu do policy
 * điều hướng dashboard.navigation quyết định, khớp mã quyền đọc
 * Backend 2c: danh sách PRODUCT_READ/PRODUCT_MANAGE song song legacy
 * PRODUCT_CATALOG/PRODUCT_MANAGEMENT; thư viện Sản phẩm mẫu cộng
 * PRODUCT_ADOPTION; cài đặt tại Điểm Kinh Doanh cộng
 * STORE_PRODUCT_READ/STORE_PRODUCT_OVERRIDE và mở cả ba ngữ cảnh
 * Hệ Thống/Chuỗi/Điểm Kinh Doanh. Backend vẫn ép quyền +
 * WorkingContext từng API.
 */
export const merchantProductListRoutes: Routes = [
  { path: '', component: MerchantProductsPage, data: { merchantProductMode: 'list' } },
];

export const merchantProductTemplateRoutes: Routes = [
  { path: '', component: MerchantProductsPage, data: { merchantProductMode: 'templates' } },
];

export const merchantStoreSellingRoutes: Routes = [
  { path: '', component: MerchantProductsPage, data: { merchantProductMode: 'store-selling' } },
];
