import { Routes } from '@angular/router';
import { systemAuthGuard } from './core/system-auth.guard';
import { AccessStateData, SystemAccessStateComponent } from './shared/access-state.component';
import { SystemLayoutComponent } from './layout/system-layout.component';

/** Helper khai báo trang trạng thái truy cập ngoài layout quản trị. */
function accessState(path: string, data: AccessStateData): Routes[number] {
  return { path, component: SystemAccessStateComponent, data };
}

/**
 * Routing chính của System Portal: chỉ khai báo khung layout, guard và
 * lazy-load từng feature. Định nghĩa panel/field của mỗi trang nằm trong
 * thư mục feature tương ứng (features/<tên>/<tên>.routes.ts) để sửa độc lập.
 * Guard kiểm tra bằng chứng System membership, Backend Authorization
 * vẫn là thẩm quyền cuối cho từng API.
 */
export const routes: Routes = [
  {
    path: '',
    component: SystemLayoutComponent,
    canActivate: [systemAuthGuard],
    children: [
      { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
      { path: 'dashboard', loadChildren: () => import('./features/dashboard/dashboard.routes').then(m => m.dashboardRoutes) },
      { path: 'system-members', loadChildren: () => import('./features/system-members/system-members.routes').then(m => m.systemMembersRoutes) },
      { path: 'member-directory', loadChildren: () => import('./features/member-directory/member-directory.routes').then(m => m.memberDirectoryRoutes) },
      { path: 'system-roles', loadChildren: () => import('./features/system-roles/system-roles.routes').then(m => m.systemRolesRoutes) },
      { path: 'system-units', loadChildren: () => import('./features/system-units/system-units.routes').then(m => m.systemUnitsRoutes) },
      { path: 'system-categories', loadChildren: () => import('./features/system-categories/system-categories.routes').then(m => m.systemCategoriesRoutes) },
      { path: 'system-products', loadChildren: () => import('./features/system-products/system-products.routes').then(m => m.systemProductsRoutes) },
      { path: 'system-vat-classifications', loadChildren: () => import('./features/system-vat-classifications/system-vat-classifications.routes').then(m => m.systemVatClassificationsRoutes) },
      { path: 'system-audit', loadChildren: () => import('./features/system-audit/system-audit.routes').then(m => m.systemAuditRoutes) },
      { path: 'machine/rules', loadChildren: () => import('./features/machine/rules/rules.routes').then(m => m.machineRulesRoutes) },
      { path: 'machine/legal-knowledge', loadChildren: () => import('./features/machine/legal-knowledge/legal-knowledge.routes').then(m => m.machineLegalKnowledgeRoutes) },
      { path: 'machine/models', loadChildren: () => import('./features/machine/models/models.routes').then(m => m.machineModelsRoutes) },
      { path: 'machine/model-evaluation', loadChildren: () => import('./features/machine/model-evaluation/model-evaluation.routes').then(m => m.machineModelEvaluationRoutes) },
      { path: 'machine/fine-tuning', loadChildren: () => import('./features/machine/fine-tuning/fine-tuning.routes').then(m => m.machineFineTuningRoutes) },
      { path: 'machine/runtime', loadChildren: () => import('./features/machine/runtime/runtime.routes').then(m => m.machineRuntimeRoutes) },
      { path: 'machine/jobs', loadChildren: () => import('./features/machine/jobs/jobs.routes').then(m => m.machineJobsRoutes) },
      { path: 'machine/data-governance', loadChildren: () => import('./features/machine/data-governance/data-governance.routes').then(m => m.machineDataGovernanceRoutes) },
      { path: 'machine/membership-projection', loadChildren: () => import('./features/machine/membership-projection/membership-projection.routes').then(m => m.machineMembershipProjectionRoutes) },
    ],
  },
  accessState('login-required', {
    kind: 'empty',
    title: 'Đăng nhập System Portal',
    description:
      'Phiên làm việc chưa được xác thực (401). Vui lòng đăng nhập bằng tài khoản System hợp lệ qua cổng xác thực POS Advance.',
    code: 'UNAUTHENTICATED',
  }),
  accessState('forbidden', {
    kind: 'error',
    title: 'Không có quyền truy cập System Portal',
    description:
      'Tài khoản hiện tại không có bằng chứng System membership (exact realm System + Core SystemMembership ACTIVE) do Backend xác minh.',
    code: 'ACCESS_DENIED',
  }),
  accessState('blocked-authorization', {
    kind: 'blocked',
    title: 'Chưa xác minh được quyền hệ thống',
    description:
      'Backend chưa công bố catalogue View/Action hệ thống hoặc bằng chứng System membership đủ để mở layout quản trị.',
    code: 'BLOCKED_AUTHORIZATION_CATALOGUE',
  }),
  accessState('account-locked', {
    kind: 'error',
    title: 'Tài khoản đang bị khóa',
    description:
      'Tài khoản của bạn đã bị quản trị viên hệ thống khóa. Vui lòng đăng xuất và liên hệ quản trị viên POS Advance để được mở khóa.',
    code: 'ACCOUNT_LOCKED',
  }),
  accessState('account-suspended', {
    kind: 'error',
    title: 'Tài khoản đang bị đình chỉ',
    description:
      'Tài khoản của bạn đang bị đình chỉ tạm thời. Vui lòng đăng xuất và đăng nhập lại sau khi hết thời hạn đình chỉ, hoặc liên hệ quản trị viên POS Advance.',
    code: 'ACCOUNT_SUSPENDED',
  }),
  accessState('server-error', {
    kind: 'error',
    title: 'Lỗi hệ thống',
    description: 'Không xác minh được phiên đăng nhập với Backend.',
    code: 'SERVER_ERROR',
  }),
  { path: '**', redirectTo: '' },
];
