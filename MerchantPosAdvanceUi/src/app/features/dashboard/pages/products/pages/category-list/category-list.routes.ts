import { Routes } from '@angular/router';
import { CategoryListPage } from './category-list.page';

/**
 * Route của feature Category Merchant Portal, tách khỏi app.routes.ts
 * để sửa độc lập (mục 5.2). Hai trang sidebar riêng dùng chung
 * component, khóa nguồn danh mục bằng route data categorySourceMode:
 * danh mục của doanh nghiệp (MERCHANT) và danh mục mẫu hệ thống
 * (SYSTEM, vẫn tùy chỉnh bản sao tại chỗ). Guard quyền/menu do policy
 * điều hướng của route cha và Backend quyết định cuối cùng; trang tự
 * ẩn nút ghi ở GROUP/STORE và theo cờ editable/copyable/
 * statusEditable của Backend.
 */
export const categoryListRoutes: Routes = [
  { path: '', component: CategoryListPage, data: { categorySourceMode: 'MERCHANT' } },
];

export const systemCategoryTemplateRoutes: Routes = [
  { path: '', component: CategoryListPage, data: { categorySourceMode: 'SYSTEM' } },
];
