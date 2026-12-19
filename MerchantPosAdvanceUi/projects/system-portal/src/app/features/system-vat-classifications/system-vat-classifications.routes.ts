import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SystemSessionService } from '../../core/system-session.service';
import { systemVatAccess } from './system-vat-classifications.api';
import { SystemVatClassificationsPageComponent } from './system-vat-classifications.page';

/**
 * Guard route phân loại thuế hệ thống: chỉ mở khi catalogue
 * View/Action Backend công bố SYSTEM_VAT (SYSTEM_VAT_READ/MANAGE).
 * Không quyền thì menu ẩn và vào thẳng URL bị chặn; Backend vẫn ép
 * quyền từng API.
 */
export const systemVatGuard: CanActivateFn = () => {
  const session = inject(SystemSessionService);
  const router = inject(Router);
  return systemVatAccess(session.views()).canRead
    ? true
    : router.createUrlTree(['/forbidden']);
};

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemVatClassificationsRoutes: Routes = [
  {
    path: '',
    component: SystemVatClassificationsPageComponent,
    canActivate: [systemVatGuard],
  },
];
