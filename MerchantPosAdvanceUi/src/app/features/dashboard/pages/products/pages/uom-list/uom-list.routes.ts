import { Routes } from '@angular/router';
import { UomListPage } from './uom-list.page';

/**
 * Route đơn vị tính Chuỗi Kinh Doanh (Đợt 3A Commit 4), tách khỏi
 * app.routes.ts. Guard quyền/menu do policy điều hướng
 * (dashboard.navigation) quyết định với anyOf khớp 1–1 mã quyền đọc
 * @RequirePermission Backend của GET /api/v1/units/manage:
 * UOM_READ, UOM_MANAGE, PRODUCT_CATALOG, PRODUCT_MANAGEMENT,
 * POS_OPERATION, PRICE_CATALOG (UOM_READ_PERMISSIONS). Backend vẫn
 * ép quyền + WorkingContext từng API; trang ẩn nút ghi ở Hệ Thống
 * Kinh Doanh/Điểm Kinh Doanh và tab đơn vị hệ thống.
 */
export const uomListRoutes: Routes = [
  { path: '', component: UomListPage },
];
