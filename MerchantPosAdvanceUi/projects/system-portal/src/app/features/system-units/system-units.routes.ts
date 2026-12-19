import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SystemSessionService } from '../../core/system-session.service';
import { systemUnitAccess } from './system-units.api';
import { SystemUnitsPageComponent } from './system-units.page';

/**
 * Guard route đơn vị hệ thống: chỉ mở khi catalogue View/Action
 * Backend công bố SYSTEM_UOM (SYSTEM_UOM_READ/MANAGE song song legacy
 * SYSTEM_UNIT_MANAGEMENT). Không quyền thì menu ẩn và vào thẳng URL
 * bị chặn; Backend vẫn ép quyền từng API.
 */
export const systemUnitGuard: CanActivateFn = () => {
  const session = inject(SystemSessionService);
  const router = inject(Router);
  return systemUnitAccess(session.views()).canRead
    ? true
    : router.createUrlTree(['/forbidden']);
};

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemUnitsRoutes: Routes = [
  { path: '', component: SystemUnitsPageComponent, canActivate: [systemUnitGuard] },
];
