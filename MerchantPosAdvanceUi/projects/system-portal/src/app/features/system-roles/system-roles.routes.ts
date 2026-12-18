import { Routes } from '@angular/router';
import { SystemFieldDefinition } from '../../shared/section-page.component';
import { section } from '../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
const PERMISSION_FIELDS: readonly SystemFieldDefinition[] = [
  { key: 'code', label: 'Mã permission' },
  { key: 'resource', label: 'Tài nguyên' },
  { key: 'action', label: 'Hành động' },
  { key: 'permissionScope', label: 'Phạm vi' },
  { key: 'description', label: 'Mô tả' },
  { key: 'status', label: 'Trạng thái' },
];
export const systemRolesRoutes: Routes = [
  section('', {
        title: 'System Roles & Permissions',
        description: 'Danh mục permission hệ thống; Backend yêu cầu ROLE_MANAGEMENT.',
        panels: [
          { title: 'Danh mục permission', loader: 'listPermissions', fields: PERMISSION_FIELDS },
        ],
      }),
];
