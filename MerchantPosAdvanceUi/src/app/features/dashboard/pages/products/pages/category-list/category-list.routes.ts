import { Routes } from '@angular/router';
import { CategoryListPage } from './category-list.page';

/**
 * Route của feature Category Merchant Portal, tách khỏi app.routes.ts
 * để sửa độc lập (mục 5.2). Guard quyền/menu do policy điều hướng của
 * route cha và Backend quyết định cuối cùng; trang tự ẩn nút ghi ở
 * GROUP/STORE và theo cờ editable/copyable/statusEditable của Backend.
 */
export const categoryListRoutes: Routes = [
  { path: '', component: CategoryListPage },
];
