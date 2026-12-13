import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, input, OnChanges, Output, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { MultiSelectModule } from 'primeng/multiselect';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RoleManagementService } from '../../../../../../core/services/merchants/role-management.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, STAFF_ASSIGN_POLICY } from '../../../../../../core/authorization/permissions';
import { AssignableRole, ApprovalPending, MerchantAssignmentFacts, RoleAudit, StaffAccess, permissionPreview } from '../../../../../../core/models/staff-access.model';
import { ROLE_AUDIT_LABELS } from '../../models/role-audit.labels';
@Component({selector:'app-staff-access-dialog',standalone:true,imports:[CommonModule,FormsModule,DialogModule,MultiSelectModule,TableModule],templateUrl:'./staff-access-dialog.component.html',changeDetection:ChangeDetectionStrategy.OnPush})
export class StaffAccessDialogComponent implements OnChanges {
  readonly membershipId = input.required<string>(); readonly membershipType = input(''); @Output() closed = new EventEmitter<void>(); @Output() changed = new EventEmitter<void>();
  readonly authorization = inject(AuthorizationFacade); get permissions() { return PERMISSIONS; } get auditLabels() { return ROLE_AUDIT_LABELS; }
  private readonly service = inject(RoleManagementService); private readonly destroy = inject(DestroyRef);
  readonly access = signal<StaffAccess | null>(null); readonly roles = signal<AssignableRole[]>([]); readonly roleIds = signal<string[]>([]); readonly storeIds = signal<string[]>([]); readonly reason = signal('');
  readonly assignment = signal<MerchantAssignmentFacts | null>(null);
  readonly notice = signal<string | null>(null);
  readonly terminationOpen = signal(false);
  readonly terminationReason = signal('');
  private terminationAttempt?: { payload: string; key: string };
  readonly canTerminate = computed(() => this.assignment()?.workingStatus === 'WORKING'
    && this.membershipType() === 'MERCHANT_STAFF' && this.authorization.isOwner()
    && this.membershipId() !== this.authorization.membershipId()
    && this.authorization.can(PERMISSIONS.MEMBERSHIP.TERMINATION));
  readonly loading = signal(false); readonly busy = signal(false); readonly error = signal<string | null>(null);
  readonly history = signal<RoleAudit[]>([]); readonly historyTotal = signal(0); readonly historyLoading = signal(false); readonly showHistory = signal(false);
  readonly canManageTarget = computed(() => this.membershipType() === 'MERCHANT_STAFF' && this.membershipId() !== this.authorization.membershipId() && this.authorization.canAccess(STAFF_ASSIGN_POLICY));
  readonly canAssign = computed(() => this.canManageTarget() && this.access()?.status === 'ACTIVE');
  readonly canStores = computed(() => this.canAssign() && this.authorization.can(PERMISSIONS.MEMBERSHIP.MANAGEMENT));
  readonly preview = computed(() => permissionPreview(this.roles(),this.roleIds()));
  readonly options = computed(() => { const all = new Map<string,AssignableRole>(); [...(this.access()?.roles ?? []),...this.roles()].forEach(role => all.set(role.roleId,role)); return [...all.values()]; });
  readonly confirmRevoke = signal<string | null>(null);
  ngOnChanges() { if(this.membershipId()) this.load(); }
  load() {
    this.loading.set(true); this.error.set(null);
    this.assignment.set(null);
    forkJoin({assignment:this.service.assignmentFacts(this.membershipId()).pipe(catchError(() => of(null))),access:this.service.staffAccess(this.membershipId()),roles:this.canManageTarget()?this.service.assignable():of([] as AssignableRole[])}).pipe(finalize(() => this.loading.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => {this.assignment.set(result.assignment?.merchantId === result.access.merchantId ? result.assignment : null);
      this.access.set(result.access);this.roles.set(result.roles);this.roleIds.set(result.access.roles.map(role => role.roleId));this.storeIds.set(result.access.storeIds);},error: error => {this.access.set(null);this.error.set(error?.message ?? 'Không thể tải phân quyền nhân viên.');}});
  }
  saveRoles(addOnly = false) {
    const access=this.access();if(!access || !this.canAssign() || !this.roleIds().length || this.busy()) return;
    this.busy.set(true);this.error.set(null);
    const storeId = this.assignment() && access.storeIds.length === 1 ? access.storeIds[0] : undefined;
    const request = addOnly ? this.service.addRoles(this.membershipId(), this.roleIds(), access.version, storeId)
      : this.service.replaceRoles(this.membershipId(), this.roleIds(), access.version, storeId);
    request.pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => this.mutationResult(result),error: error => this.error.set(error?.message ?? 'Không thể cập nhật vai trò.')});
  }
  revoke() {
    const access=this.access();const roleId=this.confirmRevoke();if(!access || !roleId || !this.canAssign() || this.busy()) return;
    this.busy.set(true);this.confirmRevoke.set(null);
    this.service.revokeRole(this.membershipId(),roleId,access.version).pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => this.mutationResult(result),error: error => this.error.set(error?.message ?? 'Không thể thu hồi vai trò.')});
  }
  saveStores() {
    const access=this.access();if(!access || !this.canStores() || (!this.storeIds().length && !this.assignment()) || !this.reason().trim() || this.busy()) return;
    this.busy.set(true);this.error.set(null);
    this.service.changeStores(this.membershipId(),this.storeIds(),access.version,this.reason().trim()).pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => this.mutationResult(result),error: error => this.error.set(error?.message ?? 'Không thể đổi cửa hàng phân công.')});
  }
  terminate() {
    const assignment = this.assignment();
    const reason = this.terminationReason().trim();
    if (!assignment || !this.canTerminate() || !reason || this.busy()) return;
    const payload = JSON.stringify([assignment.merchantMembershipAssignmentId, assignment.assignmentVersion, reason]);
    if (this.terminationAttempt?.payload !== payload) {
      this.terminationAttempt = { payload, key: crypto.randomUUID() };
    }
    this.busy.set(true);
    this.error.set(null);
    this.service.terminateStaff(this.membershipId(), assignment.assignmentVersion, reason, this.terminationAttempt.key)
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
        next: result => { this.terminationOpen.set(false); this.mutationResult(result); },
        error: error => this.error.set(error?.message ?? 'Không thể gửi yêu cầu chấm dứt.'),
      });
  }
  private mutationResult(result: unknown) {
    const pending = result as Partial<ApprovalPending> | null;
    if (pending?.code === 'APPROVAL_PENDING') {
      this.notice.set('Yêu cầu đang chờ phê duyệt hoặc thực thi.');
      return;
    }
    this.notice.set(null);
    this.updated();
  }
  private updated() {this.changed.emit();this.load();this.authorization.refresh().subscribe();}
  loadHistory(event?: TableLazyLoadEvent) {
    if(!this.authorization.can(PERMISSIONS.AUTHORIZATION.AUTHORIZATION_AUDIT)) return;
    const size=event?.rows ?? 20;const page=Math.floor((event?.first ?? 0)/size);this.showHistory.set(true);this.historyLoading.set(true);
    this.service.staffHistory(this.membershipId(),page,size).pipe(finalize(() => this.historyLoading.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => {this.history.set(result.content);this.historyTotal.set(result.totalElements);},error: () => this.error.set('Không thể tải lịch sử phân quyền nhân viên.')});
  }
}
