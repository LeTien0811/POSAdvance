import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import {
  AccountStatusAction, AccountStatusSnapshot, ACCOUNT_STATUS_ACTION_LABEL,
  accountStatusBadge, defaultSuspendedUntil, formatDateTime,
  isValidAccountStatusAction, parseDateTimeLocalValue, suspendedUntilError,
  toDateTimeLocalValue, validAccountStatusActions,
} from '../account-status.util';
import { MemberDetail, MemberDirectoryApi } from '../member-directory.api';

/** Yêu cầu mở dialog từ menu thao tác của một dòng danh bạ. */
export interface AccountStatusDialogRequest {
  readonly membershipId: string;
  readonly action: AccountStatusAction;
}

/**
 * Dialog xác nhận khóa/mở khóa/đình chỉ/gỡ đình chỉ member (commit 4/4).
 * Danh bạ chưa trả trạng thái tài khoản nên dialog luôn nạp GET chi tiết
 * mới qua switchMap (hủy request cũ), kiểm tra hành động theo trạng thái
 * thật và lấy expectedVersion từ chi tiết đó. Lý do bắt buộc 1..500;
 * đình chỉ chọn mốc kết thúc mặc định +7 ngày, không quá khứ, tối đa
 * 90 ngày. Lỗi 409 version nạp lại chi tiết nhưng giữ nguyên lý do.
 */
@Component({
  selector: 'app-account-status-dialog',
  standalone: true,
  imports: [FormsModule, DialogModule],
  templateUrl: './account-status-dialog.html',
  styleUrls: ['./account-status-dialog.css'],
})
export class AccountStatusDialogComponent {
  private readonly api = inject(MemberDirectoryApi);
  private readonly destroyRef = inject(DestroyRef);

  @Output() closed = new EventEmitter<void>();
  /** Sau thao tác thành công: trang nạp lại danh bạ giữ nguyên bộ lọc. */
  @Output() changed = new EventEmitter<void>();
  /** Trạng thái tài khoản mới nhất để trang cập nhật badge/menu của dòng. */
  @Output() statusKnown = new EventEmitter<{
    membershipId: string; snapshot: AccountStatusSnapshot;
  }>();

  private _request: AccountStatusDialogRequest | null = null;
  @Input() set request(value: AccountStatusDialogRequest | null) {
    this._request = value;
    this.visible.set(value !== null);
    if (value !== null) {
      this.action.set(value.action);
      this.reason.set('');
      this.banner.set('');
      this.resultMessage.set('');
      this.fieldErrors.set({});
      this.detail.set(null);
      this.suspendedUntilLocal.set(toDateTimeLocalValue(defaultSuspendedUntil(new Date())));
      this.loadRequests.next({ id: value.membershipId, keepReason: false });
    }
  }
  get request(): AccountStatusDialogRequest | null { return this._request; }

  readonly visible = signal(false);
  readonly detail = signal<MemberDetail | null>(null);
  readonly detailLoading = signal(false);
  readonly saving = signal(false);
  readonly banner = signal('');
  readonly resultMessage = signal('');
  readonly fieldErrors = signal<Record<string, string>>({});
  readonly action = signal<AccountStatusAction>('LOCK');
  readonly reason = signal('');
  readonly suspendedUntilLocal = signal('');

  private readonly loadRequests = new Subject<{ id: string; keepReason: boolean }>();

  readonly snapshot = computed<AccountStatusSnapshot | null>(() => {
    const detail = this.detail();
    return detail === null ? null : {
      status: detail.status,
      statusOrigin: detail.statusOrigin,
      suspendedUntil: detail.suspendedUntil,
    };
  });
  readonly badge = computed(() => accountStatusBadge(this.snapshot()));
  readonly validActions = computed<readonly AccountStatusAction[]>(() => {
    const snapshot = this.snapshot();
    return snapshot === null ? [] : validAccountStatusActions(snapshot);
  });
  /** Hành động chọn từ menu có thể đã lỗi thời so với chi tiết mới nạp. */
  readonly actionStale = computed(() => {
    const snapshot = this.snapshot();
    return snapshot !== null && !isValidAccountStatusAction(snapshot, this.action());
  });
  readonly actionLabel = computed(() => ACCOUNT_STATUS_ACTION_LABEL[this.action()]);
  readonly isSuspend = computed(() => this.action() === 'SUSPEND');
  /** Khóa/đình chỉ thu hồi phiên ngay; gia hạn đình chỉ phiên đã thu hồi trước đó. */
  readonly revokeWarning = computed(() =>
    this.action() === 'LOCK' || this.action() === 'SUSPEND');
  readonly suspendedUntil = computed(() =>
    parseDateTimeLocalValue(this.suspendedUntilLocal()));
  readonly untilError = computed(() => this.isSuspend()
    ? suspendedUntilError(this.suspendedUntil(), new Date()) : '');
  readonly minUntilLocal = computed(() => toDateTimeLocalValue(new Date()));
  readonly maxUntilLocal = computed(() =>
    toDateTimeLocalValue(new Date(Date.now() + 90 * 24 * 60 * 60 * 1000)));
  readonly confirmDisabled = computed(() => {
    if (this.detailLoading() || this.detail() === null || this.saving()) return true;
    if (this.actionStale()) return true;
    const reason = this.reason().trim();
    if (reason.length < 1 || reason.length > 500) return true;
    return this.untilError() !== '';
  });

  constructor() {
    this.loadRequests.pipe(
      tap(() => { this.detailLoading.set(true); }),
      switchMap(({ id, keepReason }) => this.api.detail(id).pipe(
        map(detail => ({ id, keepReason, detail, error: null as unknown })),
        catchError(error => of({ id, keepReason, detail: null, error })),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ id, keepReason, detail, error }) => {
      if (id !== this._request?.membershipId) return;
      this.detailLoading.set(false);
      if (error !== null || detail === null) {
        this.detail.set(null);
        this.banner.set(this.describeError(error));
        return;
      }
      this.detail.set(detail);
      if (!keepReason) this.reason.set('');
      this.fieldErrors.set({});
      this.emitKnown(detail);
    });
  }

  selectAction(action: AccountStatusAction): void {
    this.action.set(action);
    this.banner.set('');
    this.fieldErrors.set({});
    if (action === 'SUSPEND' && !this.suspendedUntilLocal()) {
      this.suspendedUntilLocal.set(toDateTimeLocalValue(defaultSuspendedUntil(new Date())));
    }
  }

  actionLabelOf(action: AccountStatusAction): string {
    return ACCOUNT_STATUS_ACTION_LABEL[action];
  }

  formatUntil(value: string | null): string {
    return formatDateTime(value);
  }

  reloadDetail(): void {
    if (this._request) {
      this.loadRequests.next({ id: this._request.membershipId, keepReason: true });
    }
  }

  confirm(): void {
    const detail = this.detail();
    if (!detail || this.confirmDisabled()) return;
    const action = this.action();
    const until = this.suspendedUntil();
    this.saving.set(true);
    this.banner.set('');
    this.resultMessage.set('');
    this.api.changeAccountStatus(detail.membershipId, action, {
      reason: this.reason().trim(),
      expectedVersion: detail.version,
      ...(action === 'SUSPEND' && until !== null
        ? { suspendedUntil: until.toISOString() } : {}),
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.saving.set(false);
        this.resultMessage.set(result.outcome === 'UNCHANGED'
          ? 'Trạng thái tài khoản không đổi (đã ở trạng thái đích).'
          : 'Đã ' + ACCOUNT_STATUS_ACTION_LABEL[action].toLowerCase() + ' thành công.');
        this.statusKnown.emit({
          membershipId: result.membershipId,
          snapshot: {
            status: result.status,
            statusOrigin: result.statusOrigin,
            suspendedUntil: result.suspendedUntil,
          },
        });
        this.changed.emit();
        this.reason.set('');
        // Nạp lại chi tiết trong dialog để badge/hành động khớp trạng thái mới.
        this.reloadDetail();
      },
      error: error => {
        this.saving.set(false);
        this.handleWriteError(error);
      },
    });
  }

  close(): void {
    if (this.saving()) return;
    this.visible.set(false);
    this.closed.emit();
  }

  private emitKnown(detail: MemberDetail): void {
    this.statusKnown.emit({
      membershipId: detail.membershipId,
      snapshot: {
        status: detail.status,
        statusOrigin: detail.statusOrigin,
        suspendedUntil: detail.suspendedUntil,
      },
    });
  }

  private handleWriteError(error: unknown): void {
    const code = error instanceof HttpErrorResponse
      ? (error.error as { status?: string } | null)?.status ?? '' : '';
    switch (code) {
      case 'MEMBER_REASON_REQUIRED':
        this.fieldErrors.set({ reason: 'Lý do là bắt buộc (1..500 ký tự).' }); return;
      case 'MEMBER_SUSPEND_UNTIL_INVALID':
        this.fieldErrors.set({
          until: 'Mốc kết thúc đình chỉ không hợp lệ (tương lai, tối đa 90 ngày).',
        }); return;
      case 'MEMBER_SELF_ACTION_DENIED':
        this.banner.set('Không tự khóa/đình chỉ tài khoản của chính mình.'); return;
      case 'MEMBER_SYSTEM_ADMIN_PROTECTED':
        this.banner.set('Không khóa/đình chỉ được tài khoản System Admin đang hoạt động.');
        return;
      case 'MEMBER_NOT_FOUND':
        this.banner.set('Member không còn tồn tại.'); this.changed.emit(); return;
      case 'MEMBER_VERSION_CONFLICT':
        this.banner.set('Dữ liệu member đã thay đổi và đã được nạp lại từ Backend, '
          + 'vui lòng kiểm tra lại trước khi xác nhận tiếp. Lý do đã nhập được giữ nguyên.');
        this.reloadDetail();
        return;
      case 'MEMBER_STATUS_CONFLICT':
        this.banner.set('Trạng thái tài khoản đã thay đổi, chi tiết đã được nạp lại. '
          + 'Hãy chọn hành động hợp lệ với trạng thái hiện tại.');
        this.reloadDetail();
        return;
      default:
        if (error instanceof HttpErrorResponse && error.status === 409) {
          this.banner.set('Trạng thái đã thay đổi, chi tiết đã được nạp lại.');
          this.reloadDetail();
          return;
        }
        this.banner.set(this.describeError(error));
    }
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Không đủ quyền thực hiện thao tác trạng thái tài khoản (403). '
          + 'Khóa/mở khóa cần SYSTEM_MEMBER_MANAGE, đình chỉ/gỡ đình chỉ cần SYSTEM_MEMBER_SUSPEND.';
      }
      if (error.status === 404) return 'Member không còn tồn tại (404).';
      if (error.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (error.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + error.status + ').';
    }
    return 'Không xác minh được dữ liệu.';
  }
}
