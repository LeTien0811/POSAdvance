import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { MultiSelectModule } from 'primeng/multiselect';
import { finalize, Observable, Subscription } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { STAFF_INVITE_POLICY, STAFF_INVITE_REVOKE_POLICY, PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ApprovalDetail, ApprovalRow, InvitationRoleCandidate, StaffInvitationService, StoreInvitationView } from '../../../../../../core/services/merchants/staff-invitation.service';
import { ApprovalPending, StaffInvitation } from '../../../../../../core/models/staff-access.model';
@Component({selector: 'app-staff-invitations',standalone: true,imports: [CommonModule,FormsModule,TableModule,DialogModule,MultiSelectModule,HasPermissionDirective],templateUrl: './staff-invitations.page.html',changeDetection: ChangeDetectionStrategy.OnPush})
export class StaffInvitationsPage {
  readonly authorization = inject(AuthorizationFacade);
  get invitePolicy() { return STAFF_INVITE_POLICY; }
  get revokePolicy() { return STAFF_INVITE_REVOKE_POLICY; }
  readonly merchantActions = computed(() => this.authorization.membershipScope() !== 'STORE');
  private readonly service = inject(StaffInvitationService); private readonly destroy = inject(DestroyRef);
  readonly rows = signal<StaffInvitation[]>([]); readonly total = signal(0); readonly page = signal(0); readonly size = signal(20); readonly loading = signal(false); readonly busy = signal(false); readonly error = signal<string | null>(null); readonly notice = signal<string | null>(null);

  private eligibilityMessage(error: any, fallback: string): string {
    const code = error?.error?.code ?? error?.error?.message ?? error?.message;
    if (code === 'MEMBER_ALREADY_WORKING') return 'Người nhận đang thuộc một không gian làm việc khác nên chưa thể nhận lời mời. Lời mời chưa được tạo/gửi.';
    if (code === 'MEMBER_RESTRICTED' || code === 'LEGACY_WORK_RECONCILIATION_REQUIRED') return 'Người nhận hiện chưa đủ điều kiện nhận lời mời. Lời mời chưa được tạo/gửi.';
    if (code === 'INVITATION_SELF_NOT_ALLOWED') return 'Không thể tự mời chính tài khoản của mình.';
    return fallback;
  }
  readonly dialog = signal(false); readonly roles = signal<InvitationRoleCandidate[]>([]); readonly roleIds = signal<string[]>([]); readonly storeIds = signal<string[]>([]);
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
  private listRequest?: Subscription;
  private storeRequest?: Subscription;
  private inboxRequest?: Subscription;
  private detailRequest?: Subscription;
  private approvalsLoaded = false;
  private loadedScope: string | null = null;
  private candidateRequest?: Subscription;
  private submission: { payload: string; key: string } | null = null;
  readonly membershipScope = signal<'MERCHANT' | 'STORE'>('MERCHANT');
  readonly workingStart = signal('');
  readonly workingEnd = signal('');
  readonly timeZoneId = signal('');

  changeMembershipScope(scope: 'MERCHANT' | 'STORE') {
    this.membershipScope.set(scope);
    this.storeIds.set([]);
    this.loadCandidates();
  }

  changeStores(storeIds: string[]) {
    this.storeIds.set(storeIds);
    this.loadCandidates();
  }

  private loadCandidates() {
    this.candidateRequest?.unsubscribe();
    this.roleIds.set([]);
    this.roles.set([]);
    this.timeZoneId.set('');
    this.formError.set(null);
    const nativeStore = this.inviteTarget() === 'STORE';
    const scope = nativeStore ? 'STORE' : this.membershipScope();
    const store = nativeStore ? this.activeStore()
      : this.storeIds().length === 1 ? this.storeIds()[0] : null;
    if (scope === 'STORE' && !store) return;
    this.rolesLoading.set(true);
    this.candidateRequest = this.service.roleCandidates(scope, store ?? undefined).pipe(
      finalize(() => this.rolesLoading.set(false)),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: result => {
        this.roles.set(result.roles);
        this.timeZoneId.set(result.timeZoneId);
      },
      error: () => this.formError.set('Không thể tải vai trò được phép gán trong phạm vi này.'),
    });
  }

  readonly firstName = signal(''); readonly lastName = signal(''); readonly email = signal(''); readonly phone = signal(''); readonly formError = signal<string | null>(null); readonly rolesLoading = signal(false);
  readonly valid = computed(() => this.authorization.canAccess(this.invitePolicy)
    && (this.inviteTarget() === 'STORE' ? !!this.activeStore() : this.merchantActions())
    && !!this.firstName().trim() && !!this.lastName().trim()
    && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.email().trim())
    && this.roleIds().length === 1 && this.roles().some(role => role.roleId === this.roleIds()[0])
    && !!this.timeZoneId() && !!this.workingStart()
    && (!this.workingEnd() || this.workingEnd() > this.workingStart()));
  readonly confirmation = signal<{invitation: StaffInvitation; action: 'revoke' | 'reissue'} | null>(null);
  constructor() {
    effect(() => {
      const store = this.activeStore();
      const merchant = this.authorization.context.merchantId();
      const member = this.authorization.membershipId();
      const ready = this.authorization.ready();
      const canReview = this.canReview();
      const scope = ready && merchant && member ? JSON.stringify([member, merchant, store]) : null;
      untracked(() => {
        if (this.loadedScope !== scope) {
          this.loadedScope = scope;
          this.listRequest?.unsubscribe();
          this.storeRequest?.unsubscribe();
          this.inboxRequest?.unsubscribe();
          this.detailRequest?.unsubscribe();
          this.candidateRequest?.unsubscribe();
          this.rows.set([]);
          this.total.set(0);
          this.page.set(0);
          this.storeRows.set([]);
          this.storeTotal.set(0);
          this.storePage.set(0);
          this.approvals.set([]);
          this.approval.set(null);
          this.trackedRequestId.set(null);
          this.approvalsLoaded = false;
          this.dialog.set(false);
          this.confirmation.set(null);
          this.error.set(null);
          if (scope) {
            this.load();
            if (store) this.loadStore();
          }
        }
        if (!scope) return;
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
    if (this.busy() || invitation.storeId !== this.activeStore()
      || !this.authorization.canAccess(action === 'reissue' ? this.invitePolicy : this.revokePolicy)) return;
    const verb = action === 'revoke' ? 'thu hồi' : 'gửi lại';
    if (!window.confirm(`Bạn có muốn ${verb} lời mời này?`)) return;
    this.busy.set(true);
    this.service.changeStoreInvitation(invitation, action)
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
        next: () => {
          this.notice.set(action === 'revoke' ? 'Đã thu hồi lời mời Store.' : 'Đã yêu cầu gửi lại lời mời Store.');
          if (this.activeStore() === invitation.storeId) this.loadStore(this.storePage());
        },
        error: error => this.error.set(this.eligibilityMessage(error, 'Không thể cập nhật lời mời Store.')),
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
    if (!this.loadedScope) return;
    this.listRequest?.unsubscribe();
    if(event) {this.size.set(event.rows ?? 20); this.page.set(Math.floor((event.first ?? 0)/this.size()));}
    this.loading.set(true); this.error.set(null);
    this.listRequest = this.service.list(this.page(),this.size()).pipe(finalize(() => this.loading.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: page => {this.rows.set(page.content); this.total.set(page.totalElements);},error: error => {
      this.rows.set([]);
      this.total.set(0);
      switch (error?.status) {
        case 401: this.error.set('Phiên đăng nhập đã hết hạn.'); break;
        case 403: this.error.set('Bạn không có quyền xem lời mời nhân viên trong phạm vi này.'); break;
        case 404: this.error.set('Không tìm thấy danh sách lời mời nhân viên.'); break;
        default: this.error.set('Không thể tải lời mời nhân viên. Vui lòng thử lại.');
      }
    }});
  }
  open(target: 'MERCHANT' | 'STORE' = 'MERCHANT') {
    if (!this.authorization.canAccess(this.invitePolicy)) return;
    if (target === 'STORE' ? !this.activeStore() : !this.merchantActions()) return;
    this.inviteTarget.set(target);
    this.submission = null;
    this.firstName.set('');
    this.lastName.set('');
    this.email.set('');
    this.phone.set('');
    this.workingStart.set('');
    this.workingEnd.set('');
    this.membershipScope.set('MERCHANT');
    this.storeIds.set([]);
    this.dialog.set(true);
    this.loadCandidates();
  }

  invite() {
    if (!this.valid() || this.busy()) return;
    const store = this.inviteTarget() === 'STORE' ? this.activeStore() : null;
    const command = {
      firstName: this.firstName().trim(),
      lastName: this.lastName().trim(),
      email: this.email().trim(),
      roleIds: this.roleIds(),
      workingStart: this.workingStart(),
      workingEnd: this.workingEnd() || undefined,
      timeZoneId: this.timeZoneId(),
    };
    const staffCommand = { ...command, phone: this.phone().trim(),
      storeIds: this.storeIds(), membershipScope: this.membershipScope() };
    const payload = JSON.stringify([store, store ? command : staffCommand]);
    if (this.submission?.payload !== payload) this.submission = { payload, key: crypto.randomUUID() };
    const workspace = this.loadedScope;
    this.busy.set(true);
    this.formError.set(null);
    const request: Observable<StaffInvitation | StoreInvitationView | ApprovalPending> = store ? this.service.createStore(store, command, this.submission.key)
      : this.service.create(staffCommand, this.submission.key);
    request.pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
      next: result => {
        if (this.loadedScope !== workspace) return;
        this.dialog.set(false);
        if ('code' in result) this.trackedRequestId.set(result.requestId);
        this.notice.set('code' in result ? 'Yêu cầu đang chờ phê duyệt hoặc thực thi.' : 'Đã tạo lời mời.');
        if (store) this.loadStore();
        else this.load();
      },
      error: error => this.formError.set(this.eligibilityMessage(error, 'Không thể gửi lời mời.')),
    });
  }

  confirm(invitation: StaffInvitation, action: 'revoke' | 'reissue') {if (!this.merchantActions() || !this.authorization.canAccess(action === 'reissue' ? this.invitePolicy : this.revokePolicy)) return; this.confirmation.set({invitation,action});}
  execute() {
    const target = this.confirmation(); if (!target || this.busy() || !this.merchantActions()
      || !this.authorization.canAccess(target.action === 'reissue' ? this.invitePolicy : this.revokePolicy)) return;
    this.busy.set(true); const request = target.action === 'revoke' ? this.service.revoke(target.invitation) : this.service.reissue(target.invitation);
    request.pipe(finalize(() => this.busy.set(false)),takeUntilDestroyed(this.destroy)).subscribe({next: () => {this.confirmation.set(null);this.notice.set(target.action === 'revoke'?'Đã thu hồi lời mời.':'Đã xác nhận lại Role/version và xếp hàng email mới. Link cũ không còn hiệu lực.');this.load();},error: error => {this.confirmation.set(null);this.error.set(this.eligibilityMessage(error, 'Không thể xử lý lời mời.'));}});
  }
}
