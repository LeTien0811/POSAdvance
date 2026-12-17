import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { NgIcon } from '@ng-icons/core';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import {
  CommandPaletteItem,
  policyForRoute,
} from '../../../../layouts/dashboard_layout/models/dashboard.navigation';

/** Thứ tự ưu tiên cho lưới Thao tác nhanh (chỉ dùng để sắp xếp các route đã được Backend cấp phép). */
const QUICK_ACTION_PRIORITY: readonly string[] = [
  '/dashboard/orders/create',
  '/dashboard/overview',
  '/dashboard/orders/list',
  '/dashboard/products/list',
  '/dashboard/products/inventory',
  '/dashboard/products/receipt',
  '/dashboard/stores/list',
  '/dashboard/staff/directory',
  '/dashboard/staff/invitations',
  '/dashboard/settlements/overview',
  '/dashboard/settlements/cash-shifts',
  '/dashboard/transactions',
];

export interface WorkspaceFeatureGroup {
  category: string;
  items: CommandPaletteItem[];
}

@Component({
  selector: 'app-workspace-home',
  standalone: true,
  imports: [CommonModule, RouterModule, NgIcon],
  templateUrl: './workspace-home.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkspaceHomePage {
  readonly authorization = inject(AuthorizationFacade);
  readonly auth = inject(AuthService);
  readonly storeContext = inject(StoreContextService);

  readonly showAllMobileQuickActions = signal(false);

  /** Danh sách lệnh hợp lệ từ Navigation Registry đã qua AuthorizationFacade (loại trừ chính /dashboard/workspace). */
  readonly permittedCommands = computed<CommandPaletteItem[]>(() =>
    this.authorization
      .commands()
      .filter((cmd) => cmd.route !== '/dashboard/workspace'),
  );

  /** Tập con ưu tiên tối đa 8 thao tác nhanh trên Desktop (Mobile ưu tiên 4 thao tác đầu). */
  readonly quickActions = computed<CommandPaletteItem[]>(() => {
    const items = [...this.permittedCommands()];
    items.sort((a, b) => {
      const idxA = QUICK_ACTION_PRIORITY.indexOf(a.route);
      const idxB = QUICK_ACTION_PRIORITY.indexOf(b.route);
      const rankA = idxA === -1 ? Number.MAX_SAFE_INTEGER : idxA;
      const rankB = idxB === -1 ? Number.MAX_SAFE_INTEGER : idxB;
      return rankA - rankB;
    });
    return items.slice(0, 8);
  });

  /** Nhóm toàn bộ chức năng được phép theo phân hệ. */
  readonly featureGroups = computed<WorkspaceFeatureGroup[]>(() => {
    const grouped = new Map<string, CommandPaletteItem[]>();
    for (const cmd of this.permittedCommands()) {
      const category = cmd.category || 'Chức năng chung';
      const list = grouped.get(category) ?? [];
      list.push(cmd);
      grouped.set(category, list);
    }
    return Array.from(grouped.entries()).map(([category, items]) => ({ category, items }));
  });

  /** Chỉ hiển thị liên kết Việc cần xử lý khi WORK_QUEUE được cấp quyền và hợp lệ trong ngữ cảnh hiện tại. */
  readonly canAccessWorkQueue = computed(() => {
    if (!this.authorization.ready()) return false;
    const contextType = this.storeContext.contextType();
    return (
      this.authorization.can(PERMISSIONS.WORKSPACE.WORK_QUEUE) &&
      this.authorization.canAccess(policyForRoute('/dashboard/work-queue', contextType))
    );
  });

  readonly currentWorkspaceTitle = computed(() => {
    if (this.storeContext.contextType() === 'BUSINESS') {
      return this.auth.groupInfo()?.name || 'Tổng quan hệ thống kinh doanh';
    }
    if (this.storeContext.isMerchantScope()) {
      return this.auth.merchantName() || 'Toàn bộ đơn vị kinh doanh';
    }
    return this.storeContext.currentStoreName();
  });

  readonly currentWorkspaceScopeBadge = computed(() => {
    if (this.storeContext.contextType() === 'BUSINESS') return 'Phạm vi Hệ thống';
    if (this.storeContext.isMerchantScope()) return 'Phạm vi Đơn vị kinh doanh';
    return this.storeContext.contextType() === 'STORE' ? 'Phạm vi Điểm kinh doanh' : 'Chưa xác minh phạm vi';
  });

  retryAuthorization(): void {
    this.authorization.refresh().subscribe();
  }
}
