import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SystemSessionService } from '../../core/system-session.service';
import { systemProductAccess } from './system-products.api';
import { SystemProductsPageComponent } from './system-products.page';

/**
 * Guard route mẫu sản phẩm hệ thống: chỉ mở khi catalogue View/Action
 * Backend công bố SYSTEM_PRODUCTS (SYSTEM_PRODUCT_READ/MANAGE, không
 * có mã legacy). Không quyền thì menu ẩn và vào thẳng URL bị chặn;
 * Backend vẫn ép quyền từng API.
 */
export const systemProductGuard: CanActivateFn = () => {
  const session = inject(SystemSessionService);
  const router = inject(Router);
  return systemProductAccess(session.views()).canRead
    ? true
    : router.createUrlTree(['/forbidden']);
};

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemProductsRoutes: Routes = [
  { path: '', component: SystemProductsPageComponent, canActivate: [systemProductGuard] },
];
