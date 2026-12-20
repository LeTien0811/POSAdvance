import { Routes } from '@angular/router';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const machineMembershipProjectionRoutes: Routes = [
  section('', {
        title: 'Membership Projection Reconciliation',
        description: 'Chưa có giao diện đối soát. Dịch vụ chỉ cung cấp endpoint nội bộ; không dùng projection để cấp quyền người dùng.',
      }),
];
