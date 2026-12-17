import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RoleManagementService } from '../../../../../../core/services/merchants/role-management.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { BusinessRoleDefinition, SystemPermission, RoleAudit, permissionGroups, capabilityLabel } from '../../../../../../core/models/staff-access.model';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { permissionLabel, permissionGroupLabel, permissionScopeLabel, permissionDescription } from '../../../../../../core/models/permission-labels';
import { ROLE_AUDIT_LABELS } from '../../models/role-audit.labels';
@Component({selector: 'app-role-management', standalone: true, imports: [CommonModule, FormsModule, TableModule, DialogModule, SkeletonModule, HasPermissionDirective, SearchBarComponent], templateUrl: './role-management.page.html', changeDetection: ChangeDetectionStrategy.OnPush})
export class RoleManagementPage {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  readonly capabilityLabel = capabilityLabel;
  readonly permissionLabel = permissionLabel;
  readonly permissionGroupLabel = permissionGroupLabel;
  readonly permissionScopeLabel = permissionScopeLabel;
  readonly permissionDescription = permissionDescription;
  get auditLabels() { return ROLE_AUDIT_LABELS; }
  private readonly service = inject(RoleManagementService);
  private readonly destroy = inject(DestroyRef);
  readonly rows = signal<BusinessRoleDefinition[]>([]); readonly total = signal(0); readonly page = signal(0); readonly size = signal(20);
  readonly loading = signal(false); readonly busy = signal(false); readonly error = signal<string | null>(null); readonly notice = signal<string | null>(null);
  readonly keyword = signal('');
  readonly editorOpen = signal(false); readonly selected = signal<BusinessRoleDefinition | null>(null); readonly creating = signal(false);
  readonly roleScope = signal<'GROUP' | 'MERCHANT' | 'STORE'>('STORE');
  readonly catalog = signal<SystemPermission[]>([]); readonly selectedIds = signal<string[]>([]);
  readonly permSearch = signal('');
  readonly showTechnicalCodes = signal(false); // DEC-QA-16: mã kỹ thuật là tùy chọn
  readonly collapsedGroups = signal<Record<string, boolean>>({});
  readonly matrix = computed(() => {
    const list = this.catalog();
    const q = this.permSearch().trim().toLowerCase();
    const filtered = q
      ? list.filter(
          p =>
            p.code.toLowerCase().includes(q) || permissionLabel(p).toLowerCase().includes(q) ||
            p.action.toLowerCase().includes(q) ||
            (p.description && p.description.toLowerCase().includes(q)) ||
            permissionGroupLabel(p.resource).toLowerCase().includes(q)
        )
      : list;
    return permissionGroups(filtered);
  });
  toggleGroupCollapse(res: string) {
    this.collapsedGroups.update(m => ({ ...m, [res]: !m[res] }));
  }
  toggleAllInGroup(permissions: SystemPermission[], selectAll: boolean) {
    const delegableActiveIds = permissions
      .filter(p => this.canSelectPermission(p))
      .map(p => p.permissionId);
    this.selectedIds.update(current => {
      if (selectAll) {
        return [...new Set([...current, ...delegableActiveIds])];
      } else {
        const removeSet = new Set(delegableActiveIds);
        return current.filter(id => !removeSet.has(id));
      }
    });
  }
  readonly code = signal(''); readonly name = signal(''); readonly description = signal('');
  readonly editorError = signal<string | null>(null); readonly editorLoading = signal(false);
  readonly statusTarget = signal<BusinessRoleDefinition | null>(null);
  readonly transferOpen = signal(false); readonly steward = signal(''); readonly reason = signal('');
  readonly auditOpen = signal(false); readonly auditRows = signal<RoleAudit[]>([]); readonly auditTotal = signal(0); readonly auditLoading = signal(false); readonly auditError = signal<string | null>(null);
  readonly canEdit = computed(() => this.creating() ? this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT) : !!this.selected()?.editable && this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT));
  readonly canSave = computed(() => this.canEdit() && !this.editorLoading() && !this.editorError() && !!this.name().trim() && !!this.description().trim() && /^[A-Z][A-Z0-9_]{2,63}$/.test(this.code()) && this.selectedIds().length > 0 && this.selectedIds().every(id => this.catalog().some(p => p.permissionId === id && this.canSelectPermission(p))));
  canSelectPermission(permission: SystemPermission): boolean {
    // DEC-QA-14/16: backend grantable flag is authority; unclassified/system-only fail closed in UI too.
    if (permission.status !== 'ACTIVE' || permission.grantable !== true) return false;
    if (this.roleScope() === 'STORE') return permission.permissionScope === 'STORE';
    if (this.roleScope() === 'GROUP') return permission.permissionScope === 'GROUP';
    return permission.permissionScope === 'MERCHANT' || permission.permissionScope === 'STORE';
  }
  permissionDisabledReason(permission: SystemPermission): string {
    if (permission.systemOnly) return 'Chỉ hệ thống — không cấp cho vai trò doanh nghiệp';
    if (permission.grantable !== true) return 'Chưa được phân loại cấp quyền — không thể cấp';
    if (permission.status !== 'ACTIVE') return 'Quyền chưa hoạt động';
    return 'Không phù hợp phạm vi vai trò';
  }
  changeRoleScope(scope: 'GROUP' | 'MERCHANT' | 'STORE') {
    this.roleScope.set(scope);
    this.selectedIds.update(ids => ids.filter(id => this.catalog().some(p => p.permissionId === id && this.canSelectPermission(p))));
  }
  load(event?: TableLazyLoadEvent) {
    if(!this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_DIRECTORY)) return;
    if(event) { this.size.set(event.rows ?? 20); this.page.set(Math.floor((event.first ?? 0) / this.size())); }
    this.loading.set(true); this.error.set(null);
    this.service.roles(this.page(), this.size(), this.keyword()).pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: page => {this.rows.set(page.content); this.total.set(page.totalElements);}, error: () => {this.rows.set([]); this.total.set(0); this.error.set('Không thể tải vai trò. Vui lòng thử lại.');}});
  }
  search(value: string) { this.keyword.set(value.trim()); this.page.set(0); this.load(); }
  open(role?: BusinessRoleDefinition) {
    if(!role && !this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT)) return;
    this.selected.set(role ?? null); this.creating.set(!role); this.editorOpen.set(true); this.editorError.set(null); this.editorLoading.set(true); this.catalog.set([]);
    this.permSearch.set(''); this.collapsedGroups.set({});
    this.code.set(role?.code ?? ''); this.name.set(role?.name ?? ''); this.description.set(role?.description ?? ''); this.selectedIds.set(role?.permissions.map(p => p.permissionId) ?? []);
    if (role?.roleScope === 'GROUP' || role?.roleScope === 'MERCHANT' || role?.roleScope === 'STORE') {
      this.roleScope.set(role.roleScope);
    } else if (this.authorization.membershipScope() === 'STORE') {
      this.roleScope.set('STORE');
    } else if (this.authorization.membershipScope() === 'GROUP') {
      this.roleScope.set('GROUP');
    } else {
      this.roleScope.set('MERCHANT');
    }
    this.service.catalog().pipe(finalize(() => this.editorLoading.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: list => this.catalog.set(list), error: () => this.editorError.set('Không thể tải Permission Catalog. Không thể lưu khi chưa xác minh quyền. Nhà quản trị hệ thống quản lý các định nghĩa này.')});
  }
  togglePermission(id: string, checked: boolean) { this.selectedIds.update(ids => checked ? [...new Set([...ids, id])] : ids.filter(value => value !== id)); }
  save() {
    if(!this.canSave() || this.busy()) return;
    const role = this.selected(); const command = {code: this.code(), name: this.name().trim(), description: this.description().trim(), permissionCodes: this.selectedIds().map(permissionId => ({permissionId})), ...(role ? {version: role.version} : {roleScope: this.roleScope()})};
    this.busy.set(true); this.editorError.set(null);
    const request = role ? this.service.update(role.roleId, command) : this.service.create(command);
    request.pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: () => {this.editorOpen.set(false); this.notice.set('Đã lưu vai trò và lịch sử phân quyền.'); this.load(); this.authorization.refresh().subscribe();}, error: (error) => this.editorError.set(error?.message ?? 'Không thể lưu. Quyền hoặc version có thể đã thay đổi.')});
  }
  askStatus(role: BusinessRoleDefinition) { if(role.statusEditable && this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT)) this.statusTarget.set(role); }
  changeStatus() {
    const role = this.statusTarget(); if(!role || this.busy() || !this.authorization.can(PERMISSIONS.AUTHORIZATION.ROLE_MANAGEMENT)) return;
    this.busy.set(true); this.error.set(null);
    this.service.status(role, role.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE').pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: () => {this.statusTarget.set(null); this.load(); this.authorization.refresh().subscribe();}, error: error => {this.statusTarget.set(null); this.error.set(error?.message ?? 'Không thể đổi trạng thái vai trò.');}});
  }
  openTransfer(role: BusinessRoleDefinition) { if(!this.authorization.isOwner() || role.roleScope !== 'MERCHANT') return; this.selected.set(role); this.steward.set(this.authorization.membershipId()); this.reason.set(''); this.transferOpen.set(true); this.editorError.set(null); }
  transfer() {
    const role = this.selected(); if(!role || !this.authorization.isOwner() || !this.steward().trim() || !this.reason().trim() || this.busy()) return;
    this.busy.set(true);
    this.service.transfer(role, this.steward().trim(), this.reason().trim()).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: () => {this.transferOpen.set(false); this.load();}, error: error => this.editorError.set(error?.message ?? 'Không thể chuyển stewardship.')});
  }
  openHistory(role: BusinessRoleDefinition) { if(!this.authorization.can(PERMISSIONS.AUTHORIZATION.AUTHORIZATION_AUDIT)) return; this.selected.set(role); this.auditOpen.set(true); this.loadHistory(); }
  loadHistory(event?: TableLazyLoadEvent) {
    const role = this.selected(); if(!role || !this.authorization.can(PERMISSIONS.AUTHORIZATION.AUTHORIZATION_AUDIT)) return;
    const size = event?.rows ?? 20; const page = Math.floor((event?.first ?? 0) / size);
    this.auditLoading.set(true); this.auditError.set(null);
    this.service.history(role.roleId, page, size).pipe(finalize(() => this.auditLoading.set(false)), takeUntilDestroyed(this.destroy)).subscribe({next: result => {this.auditRows.set(result.content); this.auditTotal.set(result.totalElements);}, error: () => this.auditError.set('Không thể tải lịch sử phân quyền.')});
  }
}
