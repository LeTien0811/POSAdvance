import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SystemSessionService } from '../../core/system-session.service';
import { systemCategoryAccess } from './system-categories.api';
import { SystemCategoriesPageComponent } from './system-categories.page';

/**
 * Guard route danh mục hệ thống (mục 5.1): chỉ mở khi catalogue
 * View/Action Backend công bố SYSTEM_CATALOG (SYSTEM_CATEGORY_READ
 * hoặc SYSTEM_CATEGORY_MANAGE song song legacy
 * SYSTEM_CATEGORY_MANAGEMENT). Không quyền thì menu ẩn hẳn và vào
 * thẳng URL cũng bị chặn về trang forbidden; Backend vẫn ép quyền
 * từng API. Guard cha systemAuthGuard chạy trước và nạp catalogue
 * vào SystemSessionService.
 */
export const systemCategoryGuard: CanActivateFn = () => {
  const session = inject(SystemSessionService);
  const router = inject(Router);
  return systemCategoryAccess(session.views()).canRead
    ? true
    : router.createUrlTree(['/forbidden']);
};

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemCategoriesRoutes: Routes = [
  { path: '', component: SystemCategoriesPageComponent, canActivate: [systemCategoryGuard] },
];
