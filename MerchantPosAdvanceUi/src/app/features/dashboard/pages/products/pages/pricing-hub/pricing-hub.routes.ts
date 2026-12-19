import { Routes } from '@angular/router';
import { PricingHubPage } from './pricing-hub.page';

/**
 * Route bảng giá Merchant Portal (Đợt 4 Commit 3), tách khỏi
 * app.routes.ts, giữ nguyên đường dẫn dashboard/products/pricing.
 * Guard quyền/menu do policy điều hướng dashboard.navigation quyết
 * định, khớp mã quyền đọc Backend 2b: PRICING_READ/PRICING_MANAGE
 * song song legacy PRICE_CATALOG/PRICE_MANAGEMENT/
 * PRICE_SCHEDULING/BULK_PRICE_MANAGEMENT. Backend vẫn ép quyền +
 * WorkingContext từng API; Hệ Thống/Điểm chỉ đọc, Chuỗi ghi.
 */
export const pricingHubRoutes: Routes = [
  { path: '', component: PricingHubPage },
];
