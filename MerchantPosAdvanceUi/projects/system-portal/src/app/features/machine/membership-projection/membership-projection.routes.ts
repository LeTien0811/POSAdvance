import { Routes } from '@angular/router';
import { section } from '../../../shared/section-route';

/** Route của feature, tách khỏi app.routes.ts để sửa độc lập. */
export const machineMembershipProjectionRoutes: Routes = [
  section('', {
        title: 'Membership Projection Reconciliation',
        description: 'Đối soát projection; projection không phải nguồn cấp quyền.',
      }),
];
