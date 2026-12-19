import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { EMPTY, Observable, Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { AuthzContextService } from '../../../../../../core/authorization/authz-context.service';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  BusinessRoleDefinition,
  RoleAudit,
  SystemPermission,
  capabilityLabel,
  permissionGroups,
} from '../../../../../../core/models/staff-access.model';
import {
  permissionDescription,
  permissionGroupLabel,
  permissionLabel,
  permissionScopeLabel,
} from '../../../../../../core/models/permission-labels';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { ROLE_AUDIT_LABELS } from '../../models/role-audit.labels';
import {
  CustomerRoleScope,
  INCOMPLETE_PAGE_LOAD,
  RoleManagementApi,
  RolePage,
  RoleSourceTab,
  permissionDisabledReasonLabel,
  roleDisabledReasonLabel,
} from './role-management.api';

/** Chế độ modal role: tạo mới, sao chép, sửa metadata hoặc chỉ xem. */
export type RoleEditorMode = 'create' | 'copy' | 'edit' | 'view';

interface LoadRequest {
  keepNotice: boolean;
  source: RoleSourceTab;
  keyword: string;
  roleScope: CustomerRoleScope | '';
  status: 'ACTIVE' | 'INACTIVE' | '';
  page: number;
  size: number;
}

interface OptionsRequest {
  scope: CustomerRoleScope;
  existing: readonly SystemPermission[];
}

interface SaveRequest {
  mode: RoleEditorMode;
  roleId: string | null;
  request: Observable<BusinessRoleDefinition>;
}

interface StatusRequest {
  role: BusinessRoleDefinition;
  nextStatus: 'ACTIVE' | 'INACTIVE';
  request: Observable<BusinessRoleDefinition>;
}

const READ_CODES: readonly string[] = [
  PERMISSIONS.AUTHORIZATION.MEMBER_ROLE_READ,
  PERMISSIONS.AUTHORIZATION.MEMBER_ROLE_MANAGE,
  PERMISSIONS.AUTHORIZATION.ROLE_DIRECTORY,
  PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT,
];
const MANAGE_CODES: readonly string[] = [
  PERMISSIONS.AUTHORIZATION.MEMBER_ROLE_MANAGE,
  PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT,
];

/**
 * Logic view trang Vai trò & Phân quyền của Merchant Portal theo
 * WorkingContext đang chọn (contextType + id là nguồn sự thật duy nhất,
 * không suy từ merchantId/membershipScope). Hai tab Role của tổ chức /
 * Role mẫu hệ thống, bộ lọc + phân trang phía server, form tạo/sao chép/
 * sửa metadata với cờ editable/copyable/statusEditable và lý do vô hiệu
 * hóa do Backend tính. HTML ở role-management.page.html, CSS ở
 * role-management.page.css, gọi API ở role-management.api.ts.
 */
@Component({
  selector: 'app-role-management',
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, DialogModule, SkeletonModule, SearchBarComponent],
  templateUrl: './role-management.page.html',
  styleUrls: ['./role-management.page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RoleManagementPage {
  private readonly api = inject(RoleManagementApi);
  private readonly authz = inject(AuthzContextService);
  private readonly store = inject(StoreContextService);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly destroyRef = inject(DestroyRef);

  readonly capabilityLabel = capabilityLabel;
  readonly permissionLabel = permissionLabel;
  readonly permissionGroupLabel = permissionGroupLabel;
  readonly permissionScopeLabel = permissionScopeLabel;
  readonly permissionDescription = permissionDescription;
  readonly roleDisabledReasonLabel = roleDisabledReasonLabel;

  /** Không gian làm việc hiện tại suy từ một computed contextType + id. */
  readonly workspace = computed<{ type: CustomerRoleScope; id: string } | null>(() => {
    const type = this.store.contextType();
    if (type !== 'GROUP' && type !== 'MERCHANT' && type !== 'STORE') return null;
    const id =
      type === 'GROUP'
        ? this.store.groupId()
        : type === 'MERCHANT'
          ? this.store.merchantId()
          : this.store.currentStoreId();
    return id ? { type, id } : null;
  });
  readonly workspaceKey = computed(() => {
    const workspace = this.workspace();
    return workspace ? `${workspace.type}:${workspace.id}` : null;
  });
  /** Breadcrumb WorkingContext Backend trả về, chỉ hiện khi khớp cấp đang chọn. */
  readonly breadcrumb = computed<readonly string[]>(() => {
    const workspace = this.workspace();
    if (!workspace) return [];
    const context = this.store.workingContext();
    if (context?.contextType === workspace.type && context.breadcrumb?.length) {
      return context.breadcrumb.map((item) => item.name).filter(Boolean);
    }
    return [this.scopeLabel(workspace.type)];
  });
  /** Phạm vi role nhìn thấy/tạo được tại cấp context hiện tại. */
  readonly allowedScopes = computed<readonly CustomerRoleScope[]>(() => {
    switch (this.workspace()?.type) {
      case 'GROUP':
        return ['GROUP', 'MERCHANT', 'STORE'];
      case 'MERCHANT':
        return ['MERCHANT', 'STORE'];
      case 'STORE':
        return ['STORE'];
      default:
        return [];
    }
  });

  readonly canRead = computed(() => this.authz.canAny(READ_CODES));
  readonly canManage = computed(() => this.authz.canAny(MANAGE_CODES));
  readonly canAudit = computed(() => this.authz.can(PERMISSIONS.AUTHORIZATION.ROLE_AUDIT_READ));

  readonly tab = signal<RoleSourceTab>('ORGANIZATION');
  readonly keyword = signal('');
  readonly scopeFilter = signal<CustomerRoleScope | ''>('');
  readonly statusFilter = signal<'ACTIVE' | 'INACTIVE' | ''>('');
  readonly rows = signal<readonly BusinessRoleDefinition[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly saving = signal(false);

  readonly editorOpen = signal(false);
  readonly editorMode = signal<RoleEditorMode>('view');
  readonly selected = signal<BusinessRoleDefinition | null>(null);
  readonly code = signal('');
  readonly name = signal('');
  readonly description = signal('');
  readonly formScope = signal<CustomerRoleScope>('STORE');
  readonly catalog = signal<readonly SystemPermission[]>([]);
  readonly selectedIds = signal<readonly string[]>([]);
  readonly permSearch = signal('');
  readonly showTechnicalCodes = signal(false);
  readonly collapsedGroups = signal<Record<string, boolean>>({});
  readonly optionsLoading = signal(false);
  readonly optionsLoaded = signal(false);
  readonly optionsError = signal<string | null>(null);
  readonly editorError = signal<string | null>(null);
  private readonly originalIds = signal<readonly string[]>([]);
  private readonly originalGrantableIds = signal<readonly string[]>([]);
  private lastOptionsRequest: OptionsRequest | null = null;

  readonly confirmOpen = signal(false);
  readonly statusTarget = signal<BusinessRoleDefinition | null>(null);
  readonly replacementOptions = signal<readonly BusinessRoleDefinition[]>([]);
  readonly replacementRoleId = signal('');
  readonly replacementLoading = signal(false);
  readonly replacementLoaded = signal(false);
  readonly replacementError = signal<string | null>(null);
  readonly statusError = signal<string | null>(null);
  private lastReplacementRole: BusinessRoleDefinition | null = null;

  readonly historyOpen = signal(false);
  readonly historyRole = signal<BusinessRoleDefinition | null>(null);
  readonly historyRows = signal<readonly RoleAudit[]>([]);
  readonly historyTotal = signal(0);
  readonly historyPage = signal(0);
  readonly historySize = signal(20);
  readonly historyLoading = signal(false);
  readonly historyError = signal<string | null>(null);

  readonly editorTitle = computed(() => {
    switch (this.editorMode()) {
      case 'create':
        return 'Tạo vai trò của tổ chức';
      case 'copy':
        return 'Sao chép vai trò để tùy chỉnh';
      case 'edit':
        return 'Sửa vai trò';
      default:
        return 'Chi tiết vai trò';
    }
  });
  readonly canEditForm = computed(() => {
    if (!this.canManage() || this.editorMode() === 'view') return false;
    if (this.editorMode() === 'create') return true;
    if (this.editorMode() === 'copy') return !!this.selected()?.copyable;
    return !!this.selected()?.editable;
  });
  private readonly selectedGrantableIds = computed(() => {
    const selected = new Set(this.selectedIds());
    return this.catalog()
      .filter((permission) => selected.has(permission.permissionId) && this.canSelectPermission(permission))
      .map((permission) => permission.permissionId);
  });
  /** Đổi tập permission cấp được khi sửa sẽ tạo bản sao, không sửa tại chỗ. */
  readonly permissionSetChanged = computed(() => {
    if (this.editorMode() !== 'edit') return false;
    const current = new Set(this.selectedGrantableIds());
    const original = this.originalGrantableIds();
    return current.size !== original.length || original.some((id) => !current.has(id));
  });
  readonly canSave = computed(() => {
    if (!this.canEditForm() || this.saving() || !this.optionsLoaded()) return false;
    if (!this.name().trim() || !this.description().trim()) return false;
    const catalogIds = new Set(this.catalog().map((permission) => permission.permissionId));
    if (!this.selectedIds().every((id) => catalogIds.has(id))) return false;
    if (this.editorMode() === 'create') {
      return (
        /^[A-Z][A-Z0-9_]{2,63}$/.test(this.code().trim()) &&
        this.selectedGrantableIds().length > 0
      );
    }
    if (this.editorMode() === 'copy') return this.selectedGrantableIds().length > 0;
    // Sửa metadata giữ nguyên tập quyền được phép kể cả khi mọi quyền hiện
    // hữu đều thuộc phần bảo toàn (PROTECTED/capability) không cấp mới được.
    const unchanged =
      this.selectedIds().length === this.originalIds().length &&
      this.originalIds().every((id) => this.selectedIds().includes(id));
    return this.selectedGrantableIds().length > 0 || unchanged;
  });
  readonly nextStatus = computed<'ACTIVE' | 'INACTIVE'>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
  );
  readonly canConfirmStatus = computed(() => {
    const role = this.statusTarget();
    if (!role || this.saving() || !this.canManage() || !role.statusEditable) return false;
    if (this.nextStatus() === 'ACTIVE') return true;
    if (this.holderCount(role) === 0) return true;
    return this.replacementLoaded() && !!this.replacementRoleId().trim();
  });
  readonly matrix = computed(() => {
    const query = this.permSearch().trim().toLowerCase();
    const filtered = query
      ? this.catalog().filter(
          (permission) =>
            permission.code.toLowerCase().includes(query) ||
            permissionLabel(permission).toLowerCase().includes(query) ||
            permissionGroupLabel(permission.resource).toLowerCase().includes(query) ||
            (permission.description ?? '').toLowerCase().includes(query),
        )
      : this.catalog();
    return permissionGroups([...filtered]);
  });

  private loadedKey: string | null = null;
  private readonly loadRequests = new Subject<LoadRequest | null>();
  private readonly optionsRequests = new Subject<OptionsRequest | null>();
  private readonly replacementRequests = new Subject<BusinessRoleDefinition | null>();
  private readonly historyRequests = new Subject<{ roleId: string; page: number; size: number } | null>();
  private readonly saveRequests = new Subject<SaveRequest | null>();
  private readonly statusRequests = new Subject<StatusRequest | null>();

  constructor() {
    this.watchLoadRequests();
    this.watchOptionsRequests();
    this.watchReplacementRequests();
    this.watchHistoryRequests();
    this.watchSaveRequests();
    this.watchStatusRequests();
    // Đổi workspace: đóng modal, hủy mọi request đa trang/đang lưu của
    // context cũ, reset bộ lọc/trang/form để dữ liệu cũ không ghi đè.
    effect(() => {
      const key = this.workspaceKey();
      untracked(() => this.resetForWorkspace(key));
    });
    // Quyền đọc đến sau khi context đã rõ (refresh) thì nạp danh sách.
    effect(() => {
      const allowed = this.canRead();
      const key = this.workspaceKey();
      untracked(() => {
        if (allowed && key && this.loadedKey !== key) this.load();
      });
    });
  }

  scopeLabel(scope?: string | null): string {
    switch (scope) {
      case 'GROUP':
        return 'Hệ Thống Kinh Doanh';
      case 'MERCHANT':
        return 'Chuỗi Kinh Doanh';
      case 'STORE':
        return 'Điểm Kinh Doanh';
      case 'BUSINESS':
        return 'Hệ thống kinh doanh';
      case 'SYSTEM':
        return 'Hệ thống';
      default:
        return scope ?? '—';
    }
  }

  statusLabel(status: string): string {
    return status === 'ACTIVE' ? 'Đang hoạt động' : status === 'INACTIVE' ? 'Đã ngưng' : status;
  }

  sourceLabel(role: BusinessRoleDefinition): string {
    if (role.sourceKind === 'SYSTEM_TEMPLATE') return 'Role mẫu hệ thống';
    return role.createdSpaceName ?? role.ownerName ?? 'Role của tổ chức';
  }

  holderCount(role: BusinessRoleDefinition): number {
    return role.holderCount ?? 0;
  }

  permissionPreview(role: BusinessRoleDefinition): string {
    const labels = role.permissions.map((permission) => permissionLabel(permission));
    return labels.length > 3 ? `${labels.slice(0, 3).join(', ')}…` : labels.join(', ');
  }

  auditLabel(action: string): string {
    const labels: Record<string, string> = {
      ...ROLE_AUDIT_LABELS,
      ROLE_CREATE: 'Tạo vai trò',
      ROLE_UPDATE: 'Sửa vai trò',
      ROLE_COPIED: 'Sao chép vai trò',
      ROLE_TEMPLATE_COPIED: 'Sao chép role mẫu',
      ROLE_STATUS_CHANGE: 'Đổi trạng thái vai trò',
    };
    return labels[action] ?? action;
  }

  /** Tải danh sách của tab/bộ lọc/trang hiện tại; keepNotice giữ banner bản sao. */
  load(options?: { keepNotice?: boolean }): void {
    if (!this.workspace() || !this.canRead()) {
      this.loadRequests.next(null);
      this.rows.set([]);
      this.total.set(0);
      this.loading.set(false);
      if (!options?.keepNotice) this.notice.set(null);
      return;
    }
    this.loadedKey = this.workspaceKey();
    this.loadRequests.next({
      keepNotice: !!options?.keepNotice,
      source: this.tab(),
      keyword: this.keyword(),
      roleScope: this.scopeFilter(),
      status: this.statusFilter(),
      page: this.page(),
      size: this.size(),
    });
  }

  selectTab(tab: RoleSourceTab): void {
    if (this.tab() === tab) return;
    this.tab.set(tab);
    this.page.set(0);
    this.load();
  }

  search(value: string): void {
    this.keyword.set(value.trim());
    this.page.set(0);
    this.load();
  }

  onScopeFilter(value: string): void {
    this.scopeFilter.set(
      value === 'GROUP' || value === 'MERCHANT' || value === 'STORE' ? value : '',
    );
    this.page.set(0);
    this.load();
  }

  onStatusFilter(value: string): void {
    this.statusFilter.set(value === 'ACTIVE' || value === 'INACTIVE' ? value : '');
    this.page.set(0);
    this.load();
  }

  /** p-table lazy: bỏ qua lần bắn đầu khi trang/cỡ trang chưa đổi, guard size. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  openCreate(): void {
    if (!this.canManage() || this.saving() || !this.workspace()) return;
    const scope = this.workspace()!.type;
    this.prepareEditor('create', null, scope);
    this.code.set('');
    this.name.set('');
    this.description.set('');
    this.selectedIds.set([]);
    this.originalIds.set([]);
    this.originalGrantableIds.set([]);
    this.loadPermissionOptions(scope, []);
    this.editorOpen.set(true);
  }

  openView(role: BusinessRoleDefinition): void {
    if (this.saving()) return;
    this.prepareEditor('view', role, this.roleScopeOf(role));
    this.catalog.set(role.permissions);
    this.optionsLoaded.set(true);
    this.editorOpen.set(true);
  }

  openCopy(role: BusinessRoleDefinition): void {
    if (!this.canManage() || !role.copyable || this.saving()) return;
    const scope = this.roleScopeOf(role);
    this.prepareEditor('copy', role, scope);
    const suffix = ' (bản sao)';
    this.name.set(
      role.name.endsWith(suffix) ? role.name : `${role.name}${suffix}`.slice(0, 255),
    );
    this.loadPermissionOptions(scope, role.permissions);
    this.editorOpen.set(true);
  }

  openEdit(role: BusinessRoleDefinition): void {
    if (!this.canManage() || !role.editable || this.saving()) return;
    const scope = this.roleScopeOf(role);
    this.prepareEditor('edit', role, scope);
    this.loadPermissionOptions(scope, role.permissions);
    this.editorOpen.set(true);
  }

  closeEditor(): void {
    this.editorOpen.set(false);
  }

  /** Đổi phạm vi khi tạo mới: hủy nạp cũ, xóa lựa chọn, nạp lại trọn trang. */
  changeFormScope(scope: CustomerRoleScope): void {
    if (this.editorMode() !== 'create' || this.formScope() === scope) return;
    this.formScope.set(scope);
    this.selectedIds.set([]);
    this.loadPermissionOptions(scope, []);
  }

  retryPermissionOptions(): void {
    if (this.lastOptionsRequest && this.editorOpen()) {
      this.optionsRequests.next(this.lastOptionsRequest);
    }
  }

  canSelectPermission(permission: SystemPermission): boolean {
    return permission.status === 'ACTIVE' && permission.grantable === true;
  }

  permissionReason(permission: SystemPermission): string | null {
    return (
      permissionDisabledReasonLabel(permission.disabledReason) ??
      (this.canSelectPermission(permission)
        ? null
        : 'Quyền này chưa cấp được trong không gian hiện tại.')
    );
  }

  togglePermission(permission: SystemPermission, checked: boolean): void {
    if (!this.canEditForm() || !this.canSelectPermission(permission)) return;
    this.selectedIds.update((ids) =>
      checked
        ? [...new Set([...ids, permission.permissionId])]
        : ids.filter((id) => id !== permission.permissionId),
    );
  }

  toggleGroupCollapse(resource: string): void {
    this.collapsedGroups.update((map) => ({ ...map, [resource]: !map[resource] }));
  }

  toggleAllInGroup(permissions: readonly SystemPermission[], selectAll: boolean): void {
    if (!this.canEditForm()) return;
    const grantableIds = permissions
      .filter((permission) => this.canSelectPermission(permission))
      .map((permission) => permission.permissionId);
    this.selectedIds.update((ids) =>
      selectAll
        ? [...new Set([...ids, ...grantableIds])]
        : ids.filter((id) => !grantableIds.includes(id)),
    );
  }

  save(): void {
    if (!this.canSave()) return;
    const mode = this.editorMode();
    const role = this.selected();
    const permissionCodes = this.selectedIds().map((permissionId) => ({ permissionId }));
    const request =
      mode === 'create'
        ? this.api.create({
            code: this.code().trim().toUpperCase(),
            name: this.name().trim(),
            description: this.description().trim(),
            roleScope: this.formScope(),
            permissionCodes,
          })
        : this.api.update(role!.roleId, {
            version: role!.version,
            name: this.name().trim(),
            description: this.description().trim(),
            permissionCodes,
          });
    this.saveRequests.next({ mode, roleId: role?.roleId ?? null, request });
  }

  askStatus(role: BusinessRoleDefinition): void {
    if (!this.canManage() || !role.statusEditable || this.saving()) return;
    this.statusTarget.set(role);
    this.replacementRoleId.set('');
    this.replacementOptions.set([]);
    this.replacementError.set(null);
    this.statusError.set(null);
    this.lastReplacementRole = role.status === 'ACTIVE' ? role : null;
    this.replacementLoaded.set(role.status !== 'ACTIVE');
    if (role.status === 'ACTIVE') this.replacementRequests.next(role);
    this.confirmOpen.set(true);
  }

  retryReplacementOptions(): void {
    if (this.lastReplacementRole && this.confirmOpen()) {
      this.replacementRequests.next(this.lastReplacementRole);
    }
  }

  closeConfirm(): void {
    this.confirmOpen.set(false);
  }

  confirmStatus(): void {
    const role = this.statusTarget();
    if (!role || !this.canConfirmStatus()) return;
    const nextStatus = this.nextStatus();
    this.statusRequests.next({
      role,
      nextStatus,
      request: this.api.changeStatus(
        role.roleId,
        role.version,
        nextStatus,
        nextStatus === 'INACTIVE' ? this.replacementRoleId().trim() || undefined : undefined,
      ),
    });
  }

  openHistory(role: BusinessRoleDefinition): void {
    if (!this.canAudit()) return;
    this.historyRole.set(role);
    this.historyPage.set(0);
    this.historyRows.set([]);
    this.historyTotal.set(0);
    this.historyOpen.set(true);
    this.loadHistory();
  }

  loadHistory(): void {
    const role = this.historyRole();
    if (!role || !this.canAudit()) return;
    this.historyRequests.next({
      roleId: role.roleId,
      page: this.historyPage(),
      size: this.historySize(),
    });
  }

  onHistoryLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.historySize();
    if (size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.historyPage() && size === this.historySize()) return;
    this.historyPage.set(page);
    this.historySize.set(size);
    this.loadHistory();
  }

  closeHistory(): void {
    this.historyOpen.set(false);
  }

  private roleScopeOf(role: BusinessRoleDefinition): CustomerRoleScope {
    return role.roleScope === 'GROUP' || role.roleScope === 'MERCHANT' || role.roleScope === 'STORE'
      ? role.roleScope
      : (this.workspace()?.type ?? 'STORE');
  }

  private prepareEditor(
    mode: RoleEditorMode,
    role: BusinessRoleDefinition | null,
    scope: CustomerRoleScope,
  ): void {
    this.editorMode.set(mode);
    this.selected.set(role);
    this.formScope.set(scope);
    this.code.set(role?.code ?? '');
    this.name.set(role?.name ?? '');
    this.description.set(role?.description ?? '');
    // Sửa metadata: quyền PROTECTED/capability chưa chọn được chọn sẵn nhưng
    // vô hiệu hóa kèm lý do để Backend giữ nguyên link hiện hữu. Sao chép:
    // bỏ chọn sẵn các quyền không cấp được (PROTECTED/capability chưa bật)
    // nhưng vẫn hiện trong catalog kèm lý do, tránh hiểu nhầm bản sao sẽ
    // mang theo quyền ngoài trần của actor.
    const existing = role?.permissions ?? [];
    this.selectedIds.set(
      existing
        .filter((permission) => mode !== 'copy' || this.canSelectPermission(permission))
        .map((permission) => permission.permissionId),
    );
    this.originalIds.set(existing.map((permission) => permission.permissionId));
    this.originalGrantableIds.set(
      existing
        .filter((permission) => this.canSelectPermission(permission))
        .map((permission) => permission.permissionId),
    );
    this.catalog.set([]);
    this.optionsLoaded.set(false);
    this.optionsError.set(null);
    this.editorError.set(null);
    this.permSearch.set('');
    this.collapsedGroups.set({});
  }

  private loadPermissionOptions(
    scope: CustomerRoleScope,
    existing: readonly SystemPermission[],
  ): void {
    const request: OptionsRequest = { scope, existing };
    this.lastOptionsRequest = request;
    this.optionsRequests.next(request);
  }

  private resetForWorkspace(key: string | null): void {
    this.loadRequests.next(null);
    this.optionsRequests.next(null);
    this.replacementRequests.next(null);
    this.historyRequests.next(null);
    this.saveRequests.next(null);
    this.statusRequests.next(null);
    this.loadedKey = null;
    this.editorOpen.set(false);
    this.confirmOpen.set(false);
    this.historyOpen.set(false);
    this.selected.set(null);
    this.statusTarget.set(null);
    this.historyRole.set(null);
    this.tab.set('ORGANIZATION');
    this.keyword.set('');
    this.scopeFilter.set('');
    this.statusFilter.set('');
    this.page.set(0);
    this.rows.set([]);
    this.total.set(0);
    this.loading.set(false);
    this.saving.set(false);
    this.error.set(null);
    this.notice.set(null);
    this.code.set('');
    this.name.set('');
    this.description.set('');
    this.catalog.set([]);
    this.selectedIds.set([]);
    this.originalIds.set([]);
    this.originalGrantableIds.set([]);
    this.optionsLoading.set(false);
    this.optionsLoaded.set(false);
    this.optionsError.set(null);
    this.editorError.set(null);
    this.lastOptionsRequest = null;
    this.replacementOptions.set([]);
    this.replacementRoleId.set('');
    this.replacementLoading.set(false);
    this.replacementLoaded.set(false);
    this.replacementError.set(null);
    this.statusError.set(null);
    this.lastReplacementRole = null;
    this.historyRows.set([]);
    this.historyTotal.set(0);
    this.historyPage.set(0);
    this.historyLoading.set(false);
    this.historyError.set(null);
    if (key) this.load();
  }

  private watchLoadRequests(): void {
    this.loadRequests
      .pipe(
        tap((request) => {
          if (!request) return;
          this.loading.set(true);
          this.error.set(null);
          if (!request.keepNotice) this.notice.set(null);
        }),
        switchMap((request) => {
          if (!request) return EMPTY;
          return this.api.listRoles(request).pipe(
            map((page) => ({
              page: page as RolePage<BusinessRoleDefinition> | null,
              error: null as unknown,
            })),
            catchError((error) => of({ page: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ page, error }) => {
        this.loading.set(false);
        if (error !== null || page === null) {
          this.rows.set([]);
          this.total.set(0);
          this.error.set(this.describeError(error, 'Không thể tải danh sách vai trò.'));
          return;
        }
        this.rows.set(page.rows);
        this.total.set(page.total);
      });
  }

  private watchOptionsRequests(): void {
    this.optionsRequests
      .pipe(
        tap((request) => {
          if (!request) return;
          this.optionsLoading.set(true);
          this.optionsLoaded.set(false);
          this.optionsError.set(null);
          this.catalog.set([]);
        }),
        switchMap((request) => {
          if (!request) return EMPTY;
          return this.api.allPermissionOptions(request.scope).pipe(
            map((options) => {
              const byId = new Map(
                options.map((permission) => [permission.permissionId, permission]),
              );
              // Quyền hiện hữu ngoài catalog (PROTECTED bị ẩn với non-Owner)
              // vẫn hiện chọn sẵn + lý do, không âm thầm biến mất khỏi form.
              for (const permission of request.existing) {
                if (!byId.has(permission.permissionId)) {
                  byId.set(permission.permissionId, permission);
                }
              }
              return {
                catalog: [...byId.values()] as readonly SystemPermission[] | null,
                error: null as unknown,
              };
            }),
            catchError((error) => of({ catalog: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ catalog, error }) => {
        this.optionsLoading.set(false);
        if (error !== null || catalog === null) {
          this.optionsLoaded.set(false);
          this.optionsError.set(
            'Chưa nạp trọn danh sách quyền nên chưa thể lưu, tránh làm mất quyền hiện hữu. Hãy thử nạp lại.',
          );
          return;
        }
        this.catalog.set(catalog);
        this.optionsLoaded.set(true);
      });
  }

  private watchReplacementRequests(): void {
    this.replacementRequests
      .pipe(
        tap((role) => {
          if (!role) return;
          this.replacementLoading.set(true);
          this.replacementLoaded.set(false);
          this.replacementError.set(null);
          this.replacementOptions.set([]);
        }),
        switchMap((role) => {
          if (!role) return EMPTY;
          return this.api.replacementCandidates(this.roleScopeOf(role), role.roleId).pipe(
            map((options) => ({
              options: options as readonly BusinessRoleDefinition[] | null,
              error: null as unknown,
            })),
            catchError((error) => of({ options: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ options, error }) => {
        this.replacementLoading.set(false);
        if (error !== null || options === null) {
          this.replacementLoaded.set(false);
          this.replacementError.set(
            'Chưa nạp trọn danh sách role thay thế. Hãy thử nạp lại trước khi ngừng dùng role còn người giữ.',
          );
          return;
        }
        this.replacementOptions.set(options);
        this.replacementLoaded.set(true);
      });
  }

  private watchHistoryRequests(): void {
    this.historyRequests
      .pipe(
        tap((request) => {
          if (!request) return;
          this.historyLoading.set(true);
          this.historyError.set(null);
        }),
        switchMap((request) => {
          if (!request) return EMPTY;
          return this.api.history(request.roleId, request.page, request.size).pipe(
            map((page) => ({
              page: page as RolePage<RoleAudit> | null,
              error: null as unknown,
            })),
            catchError((error) => of({ page: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ page, error }) => {
        this.historyLoading.set(false);
        if (error !== null || page === null) {
          this.historyError.set(this.describeError(error, 'Không thể tải lịch sử vai trò.'));
          return;
        }
        this.historyRows.set(page.rows);
        this.historyTotal.set(page.total);
      });
  }

  private watchSaveRequests(): void {
    this.saveRequests
      .pipe(
        tap((request) => {
          if (!request) return;
          this.saving.set(true);
          this.editorError.set(null);
        }),
        switchMap((request) => {
          if (!request) return EMPTY;
          return request.request.pipe(
            map((role) => ({
              request,
              role: role as BusinessRoleDefinition | null,
              error: null as unknown,
            })),
            catchError((error) => of({ request, role: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ role, error }) => {
        this.saving.set(false);
        if (error !== null || role === null) {
          this.editorError.set(this.describeError(error, 'Không thể lưu vai trò.'));
          return;
        }
        this.editorOpen.set(false);
        this.notice.set(
          role.copiedToNewRole
            ? `Đã tạo bản sao vai trò mới “${role.name}” (${role.code}). Nhân viên đang giữ vai trò cũ chưa được chuyển sang bản sao.`
            : role.updatedInPlace
              ? `Đã cập nhật vai trò “${role.name}”.`
              : `Đã tạo vai trò “${role.name}” (${role.code}).`,
        );
        this.load({ keepNotice: true });
        this.authorization.refresh().subscribe();
      });
  }

  private watchStatusRequests(): void {
    this.statusRequests
      .pipe(
        tap((request) => {
          if (!request) return;
          this.saving.set(true);
          this.statusError.set(null);
        }),
        switchMap((request) => {
          if (!request) return EMPTY;
          return request.request.pipe(
            map((role) => ({
              request,
              role: role as BusinessRoleDefinition | null,
              error: null as unknown,
            })),
            catchError((error) => of({ request, role: null, error })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ request, role, error }) => {
        this.saving.set(false);
        if (error !== null || role === null) {
          this.statusError.set(this.describeError(error, 'Không thể đổi trạng thái vai trò.'));
          return;
        }
        this.confirmOpen.set(false);
        this.notice.set(
          request.nextStatus === 'INACTIVE'
            ? `Đã ngừng dùng vai trò “${request.role.name}”.`
            : `Đã kích hoạt lại vai trò “${request.role.name}”.`,
        );
        this.load({ keepNotice: true });
        this.authorization.refresh().subscribe();
      });
  }

  private describeError(error: unknown, fallback: string): string {
    const candidate = error as {
      message?: string;
      error?: { code?: string; message?: string };
    } | null;
    const text = [candidate?.error?.code, candidate?.error?.message, candidate?.message]
      .filter(Boolean)
      .join(' ');
    const known: Record<string, string> = {
      ROLE_CODE_ALREADY_EXISTS: 'Mã vai trò đã tồn tại. Hãy chọn mã khác.',
      ROLE_VERSION_CONFLICT:
        'Vai trò vừa được người khác thay đổi. Hãy đóng form, tải lại rồi thử lại.',
      ROLE_STEWARDSHIP_DENIED:
        'Role dùng chung của cấp trên: chỉ xem và sao chép tại đây, muốn sửa hãy chuyển lên cấp sở hữu.',
      ROLE_PERMISSION_NOT_DELEGABLE:
        'Tập quyền vượt trần cấp quyền của bạn hoặc chứa tính năng chưa chọn.',
      ROLE_SCOPE_NOT_ALLOWED_IN_CONTEXT:
        'Phạm vi vai trò không thuộc không gian làm việc hiện tại.',
      ROLE_RETIREMENT_REPLACEMENT_REQUIRED:
        'Role còn người đang giữ, cần chọn role thay thế trước khi ngừng dùng.',
      ROLE_RETIREMENT_DEPENDENCIES_EXIST:
        'Role còn người giữ ngoài không gian này hoặc lời mời/gia hạn đang tham chiếu. Hãy chuyển lên cấp sở hữu để xử lý.',
      ROLE_HOLDER_CHANGED: 'Danh sách người giữ role vừa thay đổi. Hãy tải lại rồi thử lại.',
      ROLE_NOT_FOUND: 'Không tìm thấy vai trò trong không gian làm việc hiện tại.',
      ROLE_HAS_NO_ACTIVE_PERMISSION: 'Vai trò không còn quyền đang hoạt động nào dùng được.',
      [INCOMPLETE_PAGE_LOAD]: 'Chưa nạp trọn dữ liệu. Hãy thử lại.',
    };
    for (const [code, message] of Object.entries(known)) {
      if (text.includes(code)) return message;
    }
    return candidate?.message && !/^[A-Z][A-Z0-9_]+$/.test(candidate.message)
      ? candidate.message
      : fallback;
  }
}
