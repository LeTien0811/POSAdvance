import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../../../../core/services/merchants/auth.service';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { MultiSelectModule } from 'primeng/multiselect';
import { finalize, Subscription } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { STAFF_INVITE_POLICY, PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ApprovalDetail, ApprovalRow, StaffInvitationService, StoreInvitationView } from '../../../../../../core/services/merchants/staff-invitation.service';
import { RoleManagementService } from '../../../../../../core/services/merchants/role-management.service';
import { AssignableRole, StaffInvitation, permissionPreview } from '../../../../../../core/models/staff-access.model';
@Component({selector: 'app-staff-invitations',standalone: true,imports: [CommonModule,FormsModule,TableModule,DialogModule,MultiSelectModule,HasPermissionDirective],templateUrl: './staff-invitations.page.html',changeDetection: ChangeDetectionStrategy.OnPush})
export class StaffInvitationsPage {
  readonly authorization = inject(AuthorizationFacade);
  get invitePolicy() { return STAFF_INVITE_POLICY; }
  private readonly service = inject(StaffInvitationService); private readonly rolesService = inject(RoleManagementService); private readonly destroy = inject(DestroyRef);
  readonly rows = signal<StaffInvitation[]>([]); readonly total = signal(0); readonly page = signal(0); readonly size = signal(20); readonly loading = signal(false); readonly busy = signal(false); readonly error = signal<string | null>(null); readonly notice = signal<string | null>(null);
  readonly dialog = signal(false); readonly roles = signal<AssignableRole[]>([]); readonly roleIds = signal<string[]>([]); readonly storeIds = signal<string[]>([]);
  private readonly auth = inject(AuthService);
  readonly inviteTarget = signal<'MERCHANT' | 'STORE'>('MERCHANT');
  readonly activeStore = this.authorization.context.currentStoreId;
  readonly storeRows = signal<StoreInvitationView[]>([]);
  readonly canReview = computed(() => this.authorization.can(PERMISSIONS.MEMBERSHIP.REQUEST_APPROVAL));
  readonly approvals = signal<ApprovalRow[]>([]);
  readonly approvalPage = signal(0);
  readonly canPageApprovals = signal(false);
  readonly approval = signal<ApprovalDetail | null>(null);
  readonly invitationProposal = computed(() => {
    const detail = this.approval();
    if (!detail || !Array.isArray(detail.proposal)) return null;
    const command = detail.proposal[detail.commandType === 'STORE_INVITATION' ? 1 : 0];
    if (!command || typeof command !== 'object' || typeof command.email !== 'string') return null;
    return {
      name: [command.firstName, command.lastName].filter(value => typeof value === 'string').join(' '),
      email: command.email as string,
      roles: Array.isArray(command.roleIds) ? command.roleIds.filter(id => typeof id === 'string').join(', ') : '',
    };
  });
  readonly canDecide = computed(() => {
    const request = this.approval();
    return this.canReview() && request?.status === 'PENDING_APPROVAL' && !!this.invitationProposal()
      && this.approvals().some(row => row.requestId === request.requestId);
  });
  readonly reviewReason = signal('');
  readonly reviewError = signal<string | null>(null);
  readonly reviewLoading = signal(false);
  readonly trackedRequestId = signal<string | null>(null);
  private storeRequest?: Subscription;
  private inboxRequest?: Subscription;
  private detailRequest?: Subscription;
  private approvalsLoaded = false;
  private lastStore: string | null | undefined = undefined;
  private storeSubmission: { payload: string; key: string } | null = null;
  readonly membershipScope = signal<'MERCHANT' | 'STORE'>('MERCHANT');
  readonly availableRoles = computed(() => {
    if (this.inviteTarget() === 'STORE' || this.membershipScope() === 'STORE') {
      return this.roles().filter(role => role.roleScope === 'STORE');
    }
    return this.roles();
  });
  readonly hasStoreRole = computed(() => this.availableRoles().some(
    role => role.roleScope === 'STORE' && this.roleIds().includes(role.roleId),
  ));
  changeMembershipScope(scope: 'MERCHANT' | 'STORE') {
    this.membershipScope.set(scope);
    this.roleIds.set(this.roleIds().filter(id => this.availableRoles().some(role => role.roleId === id)));
  }
  readonly firstName = signal(''); readonly lastName = signal(''); readonly email = signal(''); readonly phone = signal(''); readonly formError = signal<string | null>(null); readonly rolesLoading = signal(false);
  readonly preview = computed(() => permissionPreview(this.roles(),this.roleIds()));
  readonly sensitive = computed(() => this.preview().some(code => new Set<string>([...Object.values(PERMISSIONS.AUTHORIZATION),PERMISSIONS.MEMBERSHIP.MANAGEMENT,PERMISSIONS.FINANCE.PAYMENT_CONFIGURATION]).has(code)));
  readonly valid = computed(() => this.authorization.canAccess(this.invitePolicy) && !!this.firstName().trim() && !!this.lastName().trim() && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.email().trim()) && this.roleIds().length > 0 && (this.inviteTarget() === 'STORE' || this.storeIds().length > 0 || (this.auth.assignmentAuthority() && this.membershipScope() === 'STORE')) && (this.membershipScope() !== 'STORE' || this.storeIds().length <= 1) && (this.inviteTarget() !== 'MERCHANT' || !this.hasStoreRole() || this.storeIds().length === 1) && this.roleIds().every(id => this.roles().some(role => role.roleId === id)) && this.storeIds().every(id => this.authorization.context.stores().some(store => store.storeId === id)));
  readonly confirmation = signal<{invitation: StaffInvitation; action: 'revoke' | 'reissue'} | null>(null);
  constructor() {
    effect(() => {
      const store = this.activeStore();
      const ready = this.authorization.ready();
      const canReview = this.canReview();
      untracked(() => {
        if (this.lastStore !== store) {
          this.lastStore = store;
          this.storeRequest?.unsubscribe();
          this.storeRows.set([]);
          this.dialog.set(false);
          this.confirmation.set(null);
          if (ready && store) this.loadStore();
        }
        if (!ready) return;
        if (canReview && !this.approvalsLoaded) {
          this.approvalsLoaded = true;
          this.loadApprovals(0);
        }
      });
    });
  }

  loadStore(page = 0) {
    const store = this.activeStore();
    if (!store) return;
    this.storeRequest?.unsubscribe();
    this.storeRequest = this.service.listStore(store, page, 20)
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: result => {
          this.storeRows.set(result.content);
          this.storePage.set(page);
          this.storeTotal.set(result.totalElements);
        },
        error: error => this.error.set(error?.error?.message ?? 'Không thể tải lời mời Store.'),
      });
  }

  readonly storePage = signal(0);
  readonly storeTotal = signal(0);

  changeStoreInvitation(invitation: StoreInvitationView, action: 'reissue' | 'revoke') {
    if (this.busy() || invitation.storeId !== this.activeStore()) return;
    const verb = action === 'revoke' ? 'thu hồi' : 'gửi lại';
    if (!window.confirm(`Bạn có muốn ${verb} lời mời này?`)) return;
    this.busy.set(true);
    this.service.changeStoreInvitation(invitation, action)
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
        next: () => {
          this.notice.set(action === 'revoke' ? 'Đã thu hồi lời mời Store.' : 'Đã yêu cầu gửi lại lời mời Store.');
          if (this.activeStore() === invitation.storeId) this.loadStore(this.storePage());
        },
        error: error => this.error.set(error?.error?.message ?? 'Không thể cập nhật lời mời Store.'),
      });
  }

  loadApprovals(page: number) {
    if (!this.canReview()) return;
    this.inboxRequest?.unsubscribe();
    this.reviewLoading.set(true);
    this.reviewError.set(null);
    this.inboxRequest = this.service.approvalInbox(page, 20)
      .pipe(finalize(() => this.reviewLoading.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
        next: rows => {
          this.approvals.set(rows.filter(row => row.type === 'MERCHANT_INVITATION' || row.type === 'STORE_INVITATION'));
          this.approvalPage.set(page);
          this.canPageApprovals.set(rows.length > 0);
        },
        error: error => this.reviewError.set(error?.error?.message ?? 'Không thể tải yêu cầu chờ duyệt.'),
      });
  }

  openApproval(id: string) {
    this.detailRequest?.unsubscribe();
    this.approval.set(null);
    this.reviewReason.set('');
    this.reviewError.set(null);
    this.detailRequest = this.service.approvalDetail(id)
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: detail => this.approval.set(detail),
        error: error => this.reviewError.set(error?.error?.message ?? 'Không thể xem yêu cầu.'),
      });
  }

  decide(approve: boolean) {
    const request = this.approval();
    const reason = this.reviewReason().trim();
    if (!request || !this.canDecide() || !reason || reason.length > 1000 || this.busy()) return;
    this.busy.set(true);
    this.service.decide(request.requestId, request.version, approve, reason)
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
        next: result => {
          this.trackedRequestId.set(result.requestId);
          this.notice.set(`Đã gửi quyết định. Trạng thái hiện tại: ${result.status}.`);
          this.approval.set(null);
          this.loadApprovals(0);
        },
        error: error => {
          this.reviewError.set(error?.error?.message ?? error?.error?.status ?? 'Không thể xử lý quyết định.');
          this.approval.set(null);
        },
      });
  }

  load(event?: TableLazyLoadEvent) {
    if(event) {this.size.set(event.rows ?? 20); this.page.set(Math.floor((event.first ?? 0)/this.size()));}
    this.loading.set(true); this.error.set(null);
    this.service.list(this.page(),this.size()).pipe(finalize(() => this.loading.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: page => {this.rows.set(page.content); this.total.set(page.totalElements);},error: () => {this.rows.set([]); this.error.set('Không thể tải lời mời nhân viên.');}});
  }
  open(target: 'MERCHANT' | 'STORE' = 'MERCHANT') {
    if(!this.authorization.canAccess(this.invitePolicy)) return;
    if (target === 'STORE' && !this.activeStore()) return;
    this.inviteTarget.set(target);
    this.storeSubmission = null;
    this.dialog.set(true); this.firstName.set(''); this.lastName.set(''); this.email.set(''); this.phone.set(''); this.membershipScope.set('MERCHANT'); this.roleIds.set([]); this.storeIds.set([]); this.roles.set([]); this.formError.set(null); this.rolesLoading.set(true);
    this.rolesService.assignable().pipe(finalize(() => this.rolesLoading.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: roles => {
      if (this.dialog() && this.inviteTarget() === target) {
        this.roles.set(roles);
      }
    },error: () => this.formError.set('Không thể xác minh Role được phép gán. Không thể gửi lời mời.')});
  }
  invite() {
    if(!this.valid() || this.busy() || !this.roleIds().every(id => this.availableRoles().some(role => role.roleId === id))) return;
    const store = this.activeStore();
    if (this.inviteTarget() === 'STORE') {
      if (!store) return;
      const command = {
        firstName: this.firstName().trim(), lastName: this.lastName().trim(),
        email: this.email().trim(), roleIds: this.roleIds(),
      };
      const payload = JSON.stringify([store, command]);
      if (this.storeSubmission?.payload !== payload) this.storeSubmission = { payload, key: crypto.randomUUID() };
      this.busy.set(true);
      this.formError.set(null);
      this.service.createStore(store, command, this.storeSubmission.key)
        .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
          next: result => {
            this.dialog.set(false);
            if (this.activeStore() !== store) return;
            if ('code' in result) this.trackedRequestId.set(result.requestId);
            this.notice.set('code' in result ? `Yêu cầu đang xử lý: ${result.status}.` : 'Đã tạo lời mời Store.');
            this.loadStore();
          },
          error: error => this.formError.set(error?.error?.message ?? 'Không thể gửi lời mời Store.'),
        });
      return;
    }
    this.busy.set(true); this.formError.set(null);
    this.service.create({firstName:this.firstName().trim(),lastName:this.lastName().trim(),email:this.email().trim(),phone:this.phone().trim(),roleIds:this.roleIds(),storeIds:this.storeIds(),membershipScope:this.membershipScope()}).pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: result => {this.dialog.set(false); if ('code' in result) this.trackedRequestId.set(result.requestId); this.notice.set('code' in result && result.code === 'APPROVAL_PENDING'
      ? 'Yêu cầu mời nhân viên đang chờ phê duyệt hoặc thực thi.'
      : 'Đã tạo lời mời. Nhân viên chỉ nhận quyền sau khi chấp nhận hợp lệ.');this.load();},error: error => this.formError.set(error?.error?.message ?? error?.message ?? 'Không thể tạo lời mời.')});
  }
  confirm(invitation: StaffInvitation, action: 'revoke' | 'reissue') {if(action === 'reissue' && !this.authorization.canAccess(this.invitePolicy)) return; this.confirmation.set({invitation,action});}
  execute() {
    const target = this.confirmation(); if(!target || this.busy()) return;
    this.busy.set(true); const request = target.action === 'revoke' ? this.service.revoke(target.invitation) : this.service.reissue(target.invitation);
    request.pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: () => {this.confirmation.set(null);this.notice.set(target.action === 'revoke'?'Đã thu hồi lời mời.':'Đã xác nhận lại Role/version và xếp hàng email mới. Link cũ không còn hiệu lực.');this.load();},error: error => {this.confirmation.set(null);this.error.set(error?.message ?? 'Không thể xử lý lời mời.');}});
  }
}
