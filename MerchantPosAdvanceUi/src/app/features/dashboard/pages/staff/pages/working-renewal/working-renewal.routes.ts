import { Routes } from '@angular/router';
import { WorkingRenewalPage } from './working-renewal.page';

/**
 * Route hộp thư gia hạn của chính member, tách khỏi app.routes.ts.
 * Menu/policy /dashboard/staff/my-renewals chỉ yêu cầu đúng
 * WorkingContext, không yêu cầu MEMBERSHIP_DIRECTORY hay quyền quản lý;
 * Backend tự phục vụ /me/sign/reject enforce chính chủ và 404 chung.
 */
export const workingRenewalRoutes: Routes = [{ path: '', component: WorkingRenewalPage }];
