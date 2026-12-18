import { Routes } from '@angular/router';
import { section } from '../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const systemAuditRoutes: Routes = [
  section('', {
        title: 'System Audit',
        description: 'Nhật ký kiểm toán cấp hệ thống theo phạm vi được cấp quyền.',
      }),
];
