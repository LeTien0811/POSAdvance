import { Routes } from '@angular/router';
import { PromotionListPage } from './promotion-list.page';

/**
 * Route chương trình khuyến mãi Merchant Portal (Đợt 5 Commit 3),
 * tách khỏi app.routes.ts, đường dẫn dashboard/products/promotions.
 * Guard quyền/menu do policy điều hướng dashboard.navigation quyết
 * định, khớp mã quyền đọc Backend 2b: PROMOTION_MANAGE/
 * PROMOTION_READ/PROMOTION_CATALOG. Backend vẫn ép quyền +
 * WorkingContext từng API; Hệ Thống/Điểm chỉ đọc, Chuỗi quản trị.
 */
export const promotionListRoutes: Routes = [
  { path: '', component: PromotionListPage },
];
