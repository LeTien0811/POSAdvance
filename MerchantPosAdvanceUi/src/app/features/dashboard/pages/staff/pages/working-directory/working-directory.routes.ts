import { Routes } from '@angular/router';
import { WorkingDirectoryPage } from './working-directory.page';

/**
 * Ba trang nhân sự dùng chung một component theo WorkingContext:
 * danh bạ, đơn gia hạn quản lý và lời mời đã gửi. Tách route/sidebar để
 * mỗi việc có màn hình riêng nhưng không nhân bản logic quyền, hủy
 * request khi đổi workspace hay modal mời/gia hạn. Guard quyền do policy
 * điều hướng của từng route và Backend quyết định cuối cùng.
 */
export const workingDirectoryRoutes: Routes = [
  { path: '', component: WorkingDirectoryPage, data: { staffPageMode: 'directory' } },
];

export const workingRenewalManagementRoutes: Routes = [
  { path: '', component: WorkingDirectoryPage, data: { staffPageMode: 'renewals' } },
];

export const sentInvitationRoutes: Routes = [
  { path: '', component: WorkingDirectoryPage, data: { staffPageMode: 'invitations' } },
];
