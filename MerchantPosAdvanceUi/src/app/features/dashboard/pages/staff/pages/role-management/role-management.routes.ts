import { Routes } from '@angular/router';
import { RoleManagementPage } from './role-management.page';

/**
 * Route của trang Vai trò & Phân quyền, tách khỏi app.routes.ts để sửa độc
 * lập. Guard quyền theo WorkingContext vẫn do permissionGuard ở cấp
 * dashboard + policy điều hướng của /dashboard/staff/roles quyết định;
 * Backend là nơi enforce cuối cùng.
 */
export const roleManagementRoutes: Routes = [{ path: '', component: RoleManagementPage }];
