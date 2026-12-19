import { CommonModule } from '@angular/common';
import {
  ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { EMPTY, Observable, Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { AuthzContextService } from '../../../../../../core/authorization/authz-context.service';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StaffInvitation } from '../../../../../../core/models/staff-access.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StaffInvitationService } from '../../../../../../core/services/merchants/staff-invitation.service';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import {
  CreateInvitationCommand, INCOMPLETE_PAGE_LOAD, InvitationResult, RoleCandidateView,
  WorkingDetail, WorkingDirectoryApi, WorkingDirectoryEntry, WorkingScope, WorkspaceRef,
  collectAllPages, disabledReasonLabel, errorCode, errorStatus, invitationStatusLabel,
  renewalStatusLabel, scopeLabel, workingStatusLabel,
} from './working-directory.api';

/** Quyền xem danh bạ kỳ (mã thật đã seed, khớp cổng Backend commit 2). */
const READ_CODES = ['STAFF_READ', 'MEMBER_READ', 'MEMBERSHIP_DIRECTORY', 'STAFF_MANAGE', 'MEMBER_MANAGE'];
const MANAGE_CODES = ['STAFF_MANAGE', 'MEMBER_MANAGE'];

interface LoadRequest {
  workspace: WorkspaceRef; level: WorkingScope | ''; childSpaceId: string;
  keyword: string; status: string; page: number; size: number; keepNotice: boolean;
}
interface SaveRequest {
  kind: 'TERM' | 'ROLE' | 'SUSPEND' | 'ACTIVATE_MEMBER' | 'TERMINATE';
  workingId: string; run: () => Observable<unknown>; success: string;
}

/**
 * Danh bạ nhân viên tích hợp kỳ làm việc + mời thành viên theo
 * WorkingContext (commit 4/6). Một computed contextType + id là nguồn sự
 * thật của trang; mọi request snapshot context lúc gửi, đổi workspace hủy
 * request cũ (Subject + switchMap), đóng modal và reset filter/form.
 * Cờ thao tác và lý do vô hiệu hóa do Backend tính, FE không tự suy quyền.
 * Gia hạn: chỉ hiện canRenew/đơn sống, thao tác đầy đủ ở commit 5.
 */
@Component({
  selector: 'app-working-directory-page',
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, DialogModule, SkeletonModule, SearchBarComponent],
  templateUrl: './working-directory.page.html',
  styleUrls: ['./working-directory.page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkingDirectoryPage {
  private readonly api = inject(WorkingDirectoryApi);
  private readonly invitations = inject(StaffInvitationService);
  private readonly authz = inject(AuthzContextService);
  private readonly store = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly scopeLabel = scopeLabel;
  readonly workingStatusLabel = workingStatusLabel;
  readonly disabledReasonLabel = disabledReasonLabel;
  readonly renewalStatusLabel = renewalStatusLabel;

  /** Không gian làm việc hiện tại từ một computed contextType + id. */
  readonly workspace = computed<WorkspaceRef | null>(() => {
    const type = this.store.contextType();
    if (type !== 'GROUP' && type !== 'MERCHANT' && type !== 'STORE') return null;
    const id = type === 'GROUP' ? this.store.groupId()
      : type === 'MERCHANT' ? this.store.merchantId() : this.store.currentStoreId();
    return id ? { type, id } : null;
  });
  readonly workspaceKey = computed(() => {
    const workspace = this.workspace();
    return workspace ? `${workspace.type}:${workspace.id}` : null;
  });
  readonly breadcrumb = computed<readonly string[]>(() => {
    const workspace = this.workspace();
    if (!workspace) return [];
    const context = this.store.workingContext();
    if (context?.contextType === workspace.type && context.breadcrumb?.length) {
      return context.breadcrumb.map((item) => item.name).filter(Boolean);
    }
    return [scopeLabel(workspace.type)];
  });

  readonly canRead = computed(() => this.authz.canAny(READ_CODES));
  readonly canManage = computed(() => this.authz.canAny(MANAGE_CODES));
  readonly canAssignRole = computed(() => this.authz.can('ROLE_ASSIGN'));
  readonly canInvite = computed(() =>
    this.authz.canAll(['MEMBERSHIP_INVITATION', 'ROLE_ASSIGN']));

  /** Cấp đích mời được theo ma trận context. */
  readonly inviteScopes = computed<readonly WorkingScope[]>(() => {
    switch (this.workspace()?.type) {
      case 'GROUP': return ['GROUP', 'MERCHANT', 'STORE'];
      case 'MERCHANT': return ['MERCHANT', 'STORE'];
      case 'STORE': return ['STORE'];
      default: return [];
    }
  });
  readonly levelOptions = computed<readonly (WorkingScope | '')[]>(() => ['', ...this.inviteScopes()]);

  // Danh bạ
  readonly rows = signal<readonly WorkingDirectoryEntry[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly keyword = signal('');
  readonly levelFilter = signal<WorkingScope | ''>('');
  readonly childFilter = signal('');
  readonly statusFilter = signal('');

  // Tổ chức con (workspace-targets nạp đa trang, khử trùng ID)
  readonly targets = signal<readonly WorkspaceTarget[]>([]);
  readonly targetsLoading = signal(false);
  readonly targetsIncomplete = signal(false);
  readonly childOptions = computed(() => {
    const level = this.levelFilter();
    return this.targets().filter((target) => !level || target.type === level);
  });

  // Chi tiết kỳ + thao tác
  readonly detail = signal<WorkingDetail | null>(null);
  readonly detailOpen = signal(false);
  readonly detailLoading = signal(false);
  readonly detailError = signal<string | null>(null);
  readonly saving = signal(false);
  readonly actionReason = signal('');
  readonly termStart = signal('');
  readonly termEnd = signal('');
  readonly termTimeZone = signal('');
  readonly roleCandidates = signal<readonly RoleCandidateView[]>([]);
  readonly roleCandidatesLoading = signal(false);
  readonly selectedRoleId = signal('');

  // Form mời
  readonly inviteOpen = signal(false);
  readonly inviteSaving = signal(false);
  readonly inviteError = signal<string | null>(null);
  readonly inviteScope = signal<WorkingScope>('MERCHANT');
  readonly inviteTargetId = signal('');
  readonly inviteRoles = signal<readonly RoleCandidateView[]>([]);
  readonly inviteRolesLoading = signal(false);
  readonly inviteTimeZone = signal('');
  readonly form = signal({
    firstName: '', lastName: '', email: '', phone: '', roleId: '',
    workingStart: '', workingEnd: '',
  });
  readonly inviteTargetOptions = computed(() => {
    const workspace = this.workspace();
    const scope = this.inviteScope();
    if (!workspace) return [];
    if (scope === workspace.type) {
      return [{ type: scope, id: workspace.id, name: this.breadcrumb().at(-1) ?? scopeLabel(scope),
        merchantId: scope === 'MERCHANT' ? workspace.id : null, merchantName: null } as WorkspaceTarget];
    }
    return this.targets().filter((target) => target.type === scope);
  });
  readonly inviteValid = computed(() => {
    const value = this.form();
    return this.canInvite() && !this.targetsIncomplete() && !!this.inviteTargetId()
      && !!value.firstName.trim() && !!value.lastName.trim()
      && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.email.trim())
      && !!value.roleId && !!value.workingStart && !!this.inviteTimeZone()
      && (!value.workingEnd || value.workingEnd > value.workingStart);
  });

  // Lời mời đã gửi (list hiện có): gửi lại/thu hồi, cooldown 5 phút
  readonly inviteListOpen = signal(false);
  readonly inviteRows = signal<readonly StaffInvitation[]>([]);
  readonly inviteListLoading = signal(false);
  readonly inviteListError = signal<string | null>(null);
  readonly inviteBusyId = signal<string | null>(null);

  private loadedKey: string | null = null;
  private readonly loadRequests = new Subject<LoadRequest | null>();
  private readonly targetsRequests = new Subject<WorkspaceRef | null>();
  private readonly detailRequests = new Subject<{ workspace: WorkspaceRef; workingId: string } | null>();
  private readonly roleCandidateRequests = new Subject<{ workspace: WorkspaceRef; workingId: string } | null>();
  private readonly inviteCandidateRequests = new Subject<{
    workspace: WorkspaceRef; scope: WorkingScope; targetId: string; merchantSelector: string | null;
  } | null>();
  private readonly saveRequests = new Subject<SaveRequest | null>();
  private readonly inviteRequests = new Subject<{
    command: CreateInvitationCommand; merchantSelector: string | null;
  } | null>();
  private readonly inviteListRequests = new Subject<'LIST' | null>();

  constructor() {
    this.watchLoad();
    this.watchTargets();
    this.watchDetail();
    this.watchRoleCandidates();
    this.watchInviteCandidates();
    this.watchSave();
    this.watchInvite();
    this.watchInviteList();
    // Đổi workspace: hủy mọi fetch/lưu của context cũ, đóng modal, reset.
    effect(() => {
      const key = this.workspaceKey();
      untracked(() => this.resetForWorkspace(key));
    });
    // Quyền đọc đến sau khi context rõ (refresh) thì nạp danh bạ.
    effect(() => {
      const allowed = this.canRead();
      const key = this.workspaceKey();
      untracked(() => {
        if (allowed && key && this.loadedKey !== key) this.load();
      });
    });
  }

  private resetForWorkspace(key: string | null): void {
    this.loadRequests.next(null);
    this.targetsRequests.next(null);
    this.detailRequests.next(null);
    this.roleCandidateRequests.next(null);
    this.inviteCandidateRequests.next(null);
    this.saveRequests.next(null);
    this.inviteRequests.next(null);
    this.inviteListRequests.next(null);
    this.loadedKey = null;
    this.rows.set([]);
    this.total.set(0);
    this.page.set(0);
    this.keyword.set('');
    this.levelFilter.set('');
    this.childFilter.set('');
    this.statusFilter.set('');
    this.error.set(null);
    this.notice.set(null);
    this.loading.set(false);
    this.saving.set(false);
    this.targets.set([]);
    this.targetsLoading.set(false);
    this.targetsIncomplete.set(false);
    this.closeDetail();
    this.closeInvite();
    this.inviteListOpen.set(false);
    this.inviteRows.set([]);
    this.inviteListError.set(null);
    this.inviteBusyId.set(null);
    const workspace = this.workspace();
    if (key && workspace) {
      this.inviteScope.set(workspace.type);
      this.targetsRequests.next(workspace);
      if (this.canRead()) this.load();
    }
  }

  /** Nạp danh bạ; keepNotice giữ banner sau lưu/mời qua lần nạp lại. */
  load(options?: { keepNotice?: boolean }): void {
    const workspace = this.workspace();
    if (!workspace || !this.canRead()) {
      this.loadRequests.next(null);
      this.rows.set([]);
      this.total.set(0);
      this.loading.set(false);
      if (!options?.keepNotice) this.notice.set(null);
      return;
    }
    this.loadedKey = this.workspaceKey();
    this.loadRequests.next({
      workspace, level: this.levelFilter(), childSpaceId: this.childFilter(),
      keyword: this.keyword(), status: this.statusFilter(),
      page: this.page(), size: this.size(), keepNotice: !!options?.keepNotice,
    });
  }

  private watchLoad(): void {
    this.loadRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.loading.set(true);
        this.error.set(null);
        if (!request.keepNotice) this.notice.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.directory(request.workspace, request).pipe(
          map((result) => ({ request, result })),
          catchError((error) => of({ request, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.loading.set(false);
      if ('error' in outcome) {
        this.rows.set([]);
        this.total.set(0);
        this.error.set(errorStatus(outcome.error) === 403
          ? 'Bạn không có quyền xem danh bạ trong không gian làm việc này.'
          : 'Không thể tải danh bạ nhân viên. Vui lòng thử lại.');
        return;
      }
      this.rows.set(outcome.result.rows);
      this.total.set(outcome.result.total);
    });
  }

  /** Nạp trọn tổ chức con đa trang; nạp dở khóa lưu/mời và cho thử lại. */
  retryTargets(): void {
    const workspace = this.workspace();
    if (workspace) this.targetsRequests.next(workspace);
  }

  private watchTargets(): void {
    this.targetsRequests.pipe(
      tap((workspace) => {
        if (!workspace) return;
        this.targetsLoading.set(true);
        this.targetsIncomplete.set(false);
      }),
      switchMap((workspace) => {
        if (!workspace || workspace.type === 'STORE') {
          return of({ rows: [] as WorkspaceTarget[], incomplete: false });
        }
        const types: ('MERCHANT' | 'STORE')[] =
          workspace.type === 'GROUP' ? ['MERCHANT', 'STORE'] : ['STORE'];
        const loadType = (type: 'MERCHANT' | 'STORE') => collectAllPages(
          (page) => this.api.targets(workspace, type, page, 50),
          (target) => `${target.type}:${target.id}`,
        );
        return loadType(types[0]).pipe(
          switchMap((first) => types.length === 1
            ? of(first)
            : loadType(types[1]).pipe(map((second) => [...first, ...second]))),
          map((rows) => ({ rows, incomplete: false })),
          catchError((error) => of({
            rows: [] as WorkspaceTarget[],
            incomplete: error instanceof Error && error.message === INCOMPLETE_PAGE_LOAD,
            failed: true,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.targetsLoading.set(false);
      this.targets.set(outcome.rows);
      this.targetsIncomplete.set(outcome.incomplete || 'failed' in outcome);
    });
  }

  search(value: string): void {
    this.keyword.set(value.trim());
    this.page.set(0);
    this.load();
  }

  onLevelFilter(value: string): void {
    this.levelFilter.set(
      value === 'GROUP' || value === 'MERCHANT' || value === 'STORE' ? value : '');
    this.childFilter.set('');
    this.page.set(0);
    this.load();
  }

  onChildFilter(value: string): void {
    this.childFilter.set(value);
    this.page.set(0);
    this.load();
  }

  onStatusFilter(value: string): void {
    this.statusFilter.set(value);
    this.page.set(0);
    this.load();
  }

  /** p-table lazy: guard size và bỏ lần bắn đúp khi trang/cỡ không đổi. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  openDetail(entry: WorkingDirectoryEntry): void {
    const workspace = this.workspace();
    if (!workspace) return;
    this.detail.set(null);
    this.detailError.set(null);
    this.actionReason.set('');
    this.selectedRoleId.set('');
    this.roleCandidates.set([]);
    this.detailOpen.set(true);
    this.detailLoading.set(true);
    this.detailRequests.next({ workspace, workingId: entry.workingId });
    if (entry.canChangeRole) {
      this.roleCandidatesLoading.set(true);
      this.roleCandidateRequests.next({ workspace, workingId: entry.workingId });
    }
  }

  closeDetail(): void {
    this.detailRequests.next(null);
    this.roleCandidateRequests.next(null);
    this.detailOpen.set(false);
    this.detail.set(null);
    this.detailLoading.set(false);
    this.detailError.set(null);
    this.actionReason.set('');
    this.selectedRoleId.set('');
    this.roleCandidates.set([]);
    this.roleCandidatesLoading.set(false);
  }

  private watchDetail(): void {
    this.detailRequests.pipe(
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.detail(request.workspace, request.workingId).pipe(
          map((detail) => ({ detail })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.detailLoading.set(false);
      if ('error' in outcome) {
        this.detailError.set(errorStatus(outcome.error) === 404
          ? 'Kỳ làm việc không còn trong phạm vi không gian hiện tại.'
          : 'Không thể tải chi tiết kỳ làm việc. Vui lòng thử lại.');
        return;
      }
      this.applyDetail(outcome.detail);
    });
  }

  private applyDetail(detail: WorkingDetail): void {
    this.detail.set(detail);
    this.termStart.set(detail.entry.workingStart);
    this.termEnd.set(detail.entry.workingEnd ?? '');
    this.termTimeZone.set(detail.entry.timeZoneId);
  }

  /** Nạp lại chi tiết sau xung đột phiên bản, giữ nguyên form/lý do. */
  private reloadDetailKeepingForm(workingId: string): void {
    const workspace = this.workspace();
    if (!workspace) return;
    this.detailLoading.set(true);
    this.detailRequests.next({ workspace, workingId });
  }

  private watchRoleCandidates(): void {
    this.roleCandidateRequests.pipe(
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.roleCandidates(request.workspace, request.workingId).pipe(
          map((roles) => ({ roles })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.roleCandidatesLoading.set(false);
      if ('error' in outcome) {
        this.detailError.set('Không thể tải danh sách vai trò ứng viên. Vui lòng thử lại.');
        return;
      }
      this.roleCandidates.set(outcome.roles);
    });
  }

  /** Sửa kỳ trực tiếp: chỉ rút ngắn/timezone/PENDING; kéo dài qua gia hạn. */
  termExtensionBlocked(): boolean {
    const entry = this.detail()?.entry;
    if (!entry || entry.effectiveStatus === 'PENDING') return false;
    const end = this.termEnd();
    if (!end) return entry.workingEnd !== null;
    return entry.workingEnd === null || end > entry.workingEnd;
  }

  saveTerm(): void {
    const detail = this.detail();
    if (!detail || !detail.entry.editable || this.saving()) return;
    if (this.termExtensionBlocked()) {
      this.detailError.set('Kéo dài kỳ làm việc phải đi qua đơn gia hạn có xác nhận của thành viên (commit 5), không sửa trực tiếp tại đây.');
      return;
    }
    if (!this.actionReason().trim() || !this.termStart() || !this.termTimeZone().trim()) {
      this.detailError.set('Hãy nhập ngày bắt đầu, múi giờ và lý do sửa kỳ.');
      return;
    }
    this.saveRequests.next({
      kind: 'TERM', workingId: detail.entry.workingId,
      run: () => this.api.updateTerm(detail.entry.workingId, {
        start: this.termStart(), end: this.termEnd() || null,
        timeZoneId: this.termTimeZone().trim(), reason: this.actionReason().trim(),
        expectedVersion: detail.entry.version,
      }),
      success: 'Đã cập nhật kỳ làm việc.',
    });
  }

  saveRole(): void {
    const detail = this.detail();
    if (!detail || !detail.entry.canChangeRole || this.saving()) return;
    const candidate = this.roleCandidates().find((role) => role.roleId === this.selectedRoleId());
    if (!candidate?.assignable) {
      this.detailError.set('Hãy chọn một vai trò gán được.');
      return;
    }
    if (!this.actionReason().trim()) {
      this.detailError.set('Hãy nhập lý do đổi vai trò.');
      return;
    }
    this.saveRequests.next({
      kind: 'ROLE', workingId: detail.entry.workingId,
      run: () => this.api.changeRole(detail.entry.workingId, candidate.roleId,
        this.actionReason().trim(), detail.entry.version),
      success: 'Đã đổi vai trò của thành viên.',
    });
  }

  runMemberAction(kind: 'SUSPEND' | 'ACTIVATE_MEMBER' | 'TERMINATE'): void {
    const detail = this.detail();
    if (!detail || this.saving()) return;
    const entry = detail.entry;
    const allowed = kind === 'SUSPEND' ? entry.canSuspend
      : kind === 'ACTIVATE_MEMBER' ? entry.canActivateMember : entry.canTerminate;
    if (!allowed) return;
    if (!this.actionReason().trim()) {
      this.detailError.set('Hãy nhập lý do trước khi thực hiện.');
      return;
    }
    const reason = this.actionReason().trim();
    const run = kind === 'SUSPEND'
      ? () => this.api.suspendMember(entry.workingId, reason, entry.version)
      : kind === 'ACTIVATE_MEMBER'
        ? () => this.api.activateMember(entry.workingId, reason, entry.version)
        : () => this.api.terminate(entry.workingId, reason, entry.version);
    const success = kind === 'SUSPEND' ? 'Đã đình chỉ thành viên.'
      : kind === 'ACTIVATE_MEMBER' ? 'Đã kích hoạt lại thành viên.'
        : 'Đã chấm dứt kỳ làm việc.';
    this.saveRequests.next({ kind, workingId: entry.workingId, run, success });
  }

  private watchSave(): void {
    this.saveRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.saving.set(true);
        this.detailError.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return request.run().pipe(
          map(() => ({ request })),
          catchError((error) => of({ request, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.saving.set(false);
      if ('error' in outcome) {
        const status = errorStatus(outcome.error);
        const code = errorCode(outcome.error);
        if (status === 409 || code.includes('VERSION')) {
          // Giữ form + lý do, nạp lại chi tiết để lấy version mới.
          this.detailError.set('Dữ liệu kỳ đã thay đổi ở nơi khác. Đã nạp lại chi tiết mới nhất, nội dung bạn nhập vẫn được giữ; hãy kiểm tra rồi lưu lại.');
          this.reloadDetailKeepingForm(outcome.request.workingId);
        } else {
          this.detailError.set(status === 403
            ? 'Bạn không còn quyền thực hiện thao tác này tại phạm vi hiện tại.'
            : 'Không thể thực hiện thao tác. Vui lòng thử lại.');
        }
        return;
      }
      this.notice.set(outcome.request.success);
      this.closeDetail();
      this.load({ keepNotice: true });
    });
  }

  openInvite(): void {
    const workspace = this.workspace();
    if (!workspace || !this.canInvite()) return;
    this.inviteError.set(null);
    this.inviteScope.set(workspace.type);
    this.form.set({ firstName: '', lastName: '', email: '', phone: '', roleId: '',
      workingStart: '', workingEnd: '' });
    this.inviteOpen.set(true);
    this.selectInviteTarget(workspace.id);
  }

  closeInvite(): void {
    this.inviteCandidateRequests.next(null);
    this.inviteOpen.set(false);
    this.inviteSaving.set(false);
    this.inviteError.set(null);
    this.inviteRoles.set([]);
    this.inviteRolesLoading.set(false);
    this.inviteTargetId.set('');
    this.inviteTimeZone.set('');
  }

  onInviteScope(scope: string): void {
    if (scope !== 'GROUP' && scope !== 'MERCHANT' && scope !== 'STORE') return;
    if (!this.inviteScopes().includes(scope)) return;
    this.inviteScope.set(scope);
    const options = this.inviteTargetOptions();
    this.selectInviteTarget(options.length === 1 ? options[0].id : '');
  }

  selectInviteTarget(targetId: string): void {
    this.inviteTargetId.set(targetId);
    this.form.update((value) => ({ ...value, roleId: '' }));
    this.inviteRoles.set([]);
    this.inviteTimeZone.set('');
    const workspace = this.workspace();
    if (!workspace || !targetId) {
      this.inviteCandidateRequests.next(null);
      this.inviteRolesLoading.set(false);
      return;
    }
    this.inviteRolesLoading.set(true);
    this.inviteCandidateRequests.next({
      workspace, scope: this.inviteScope(), targetId,
      merchantSelector: this.merchantSelectorFor(this.inviteScope(), targetId),
    });
  }

  /** Selector Merchant khớp đích cho facade khi mời xuống Merchant/Store con. */
  private merchantSelectorFor(scope: WorkingScope, targetId: string): string | null {
    if (scope === 'GROUP') return null;
    if (scope === 'MERCHANT') return targetId;
    const target = this.targets().find((item) => item.type === 'STORE' && item.id === targetId);
    return target?.merchantId ?? this.store.merchantId();
  }

  private watchInviteCandidates(): void {
    this.inviteCandidateRequests.pipe(
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.inviteCandidates(request.workspace, request.scope, request.targetId,
          request.merchantSelector).pipe(
          map((result) => ({ result })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.inviteRolesLoading.set(false);
      if ('error' in outcome) {
        this.inviteError.set(this.inviteErrorMessage(outcome.error,
          'Không thể tải vai trò ứng viên cho tổ chức đích.'));
        return;
      }
      this.inviteRoles.set(outcome.result.roles);
      this.inviteTimeZone.set(outcome.result.timeZoneId);
    });
  }

  patchForm(patch: Partial<ReturnType<typeof this.form>>): void {
    this.form.update((value) => ({ ...value, ...patch }));
  }

  submitInvite(): void {
    if (!this.inviteValid() || this.inviteSaving()) return;
    const value = this.form();
    const command: CreateInvitationCommand = {
      targetScope: this.inviteScope(),
      targetId: this.inviteTargetId(),
      firstName: value.firstName.trim(),
      lastName: value.lastName.trim(),
      email: value.email.trim(),
      phone: value.phone.trim() || undefined,
      roleId: value.roleId,
      workingStart: value.workingStart,
      workingEnd: value.workingEnd || undefined,
      timeZoneId: this.inviteTimeZone(),
    };
    this.inviteRequests.next({
      command,
      merchantSelector: this.merchantSelectorFor(command.targetScope, command.targetId),
    });
  }

  private watchInvite(): void {
    this.inviteRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.inviteSaving.set(true);
        this.inviteError.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.createInvitation(request.command, request.merchantSelector).pipe(
          map((result) => ({ result })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.inviteSaving.set(false);
      if ('error' in outcome) {
        this.inviteError.set(this.inviteErrorMessage(outcome.error,
          'Không thể tạo lời mời. Vui lòng kiểm tra lại thông tin rồi thử lại.'));
        return;
      }
      const result: InvitationResult = outcome.result;
      this.notice.set(invitationStatusLabel(result.status));
      this.closeInvite();
      this.load({ keepNotice: true });
    });
  }

  private inviteErrorMessage(error: unknown, fallback: string): string {
    const code = errorCode(error);
    if (code === 'INVITATION_CONTEXT_SELECTION_REQUIRED' || errorStatus(error) === 409) {
      return 'Ngữ cảnh doanh nghiệp chưa khớp tổ chức đích. Hãy chuyển không gian làm việc sang doanh nghiệp đích rồi mời lại.';
    }
    if (code === 'INVITATION_TARGET_NOT_FOUND' || errorStatus(error) === 404) {
      return 'Không tìm thấy tổ chức đích trong phạm vi làm việc hiện tại.';
    }
    if (code === 'INVITATION_SCOPE_DENIED' || errorStatus(error) === 403) {
      return 'Bạn không có quyền mời thành viên và gán vai trò tại phạm vi này.';
    }
    return fallback;
  }

  toggleInviteList(): void {
    this.inviteListOpen.update((open) => !open);
    if (this.inviteListOpen()) this.inviteListRequests.next('LIST');
    else this.inviteListRequests.next(null);
  }

  private watchInviteList(): void {
    this.inviteListRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.inviteListLoading.set(true);
        this.inviteListError.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.invitations.list(0, 20).pipe(
          map((page) => ({ rows: page.content ?? [] })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.inviteListLoading.set(false);
      if ('error' in outcome) {
        this.inviteListError.set('Không thể tải danh sách lời mời đã gửi trong không gian này.');
        return;
      }
      this.inviteRows.set(outcome.rows);
    });
  }

  /** Gửi lại (reissue, chỉ PENDING theo Backend) / thu hồi lời mời. */
  changeInvitation(invitation: StaffInvitation, action: 'reissue' | 'revoke'): void {
    if (this.inviteBusyId() || invitation.status !== 'PENDING') return;
    this.inviteBusyId.set(invitation.invitationId);
    this.inviteListError.set(null);
    const request = action === 'reissue'
      ? this.invitations.reissue(invitation) : this.invitations.revoke(invitation);
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.inviteBusyId.set(null);
        this.notice.set(action === 'reissue'
          ? 'Đã gửi lại lời mời; liên kết cũ không còn hiệu lực.'
          : 'Đã thu hồi lời mời.');
        this.inviteListRequests.next('LIST');
      },
      error: (error) => {
        this.inviteBusyId.set(null);
        const code = errorCode(error);
        this.inviteListError.set(
          errorStatus(error) === 429 || code.includes('COOLDOWN') || code.includes('RESEND')
            ? 'Chưa thể gửi lại: mỗi lời mời chỉ gửi lại sau 5 phút. Hãy thử lại sau ít phút.'
            : 'Không thể xử lý lời mời. Vui lòng thử lại.');
      },
    });
  }

  memberName(entry: WorkingDirectoryEntry): string {
    return entry.displayName?.trim() || entry.email || 'Thành viên';
  }

  formatDate(value?: string | null): string {
    if (!value) return '—';
    const date = value.slice(0, 10);
    const parts = date.split('-');
    return parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : value;
  }
}
