import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { AccountStatusSnapshot, accountStatusBadge } from '../account-status.util';
import { MemberDetail, MemberDirectoryApi, PasswordResetResult } from '../member-directory.api';
import {
  PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP, formatRetryAt,
  isValidPasswordResetReason, maskEmail,
} from '../password-reset.util';

/** Yêu cầu mở dialog từ menu thao tác của một dòng danh bạ. */
export interface PasswordResetDialogRequest {
  readonly membershipId: string;
  readonly displayName: string;
  readonly email: string;
}

/**
 * Dialog xác nhận đặt lại mật khẩu member (commit 3/3). Không có ô
 * nhập mật khẩu: Backend gửi mail đặt lại qua Keycloak và thu hồi mọi
 * phiên đăng nhập của member ngay lập tức. Danh bạ chưa trả trạng
 * thái tài khoản nên dialog nạp GET chi tiết mới qua switchMap (hủy
 * request cũ khi mở member khác) và chỉ cho xác nhận khi ACTIVE.
 * Lý do bắt buộc 1..500 sau trim; lỗi giữ nguyên lý do đã nhập.
 */
@Component({
  selector: 'app-password-reset-dialog',
  standalone: true,
  imports: [FormsModule, DialogModule],
  templateUrl: './password-reset-dialog.html',
  styleUrls: ['./password-reset-dialog.css'],
})
export class PasswordResetDialogComponent {
  private readonly api = inject(MemberDirectoryApi);
  private readonly destroyRef = inject(DestroyRef);

  @Output() closed = new EventEmitter<void>();
  /** Gửi mail thành công: trang đóng dialog và hiện banner maskedEmail. */
  @Output() sent = new EventEmitter<PasswordResetResult>();
  /** Trạng thái tài khoản mới nhất để trang cập nhật badge/menu của dòng. */
  @Output() statusKnown = new EventEmitter<{
    membershipId: string; snapshot: AccountStatusSnapshot;
  }>();

  private _request: PasswordResetDialogRequest | null = null;
  @Input() set request(value: PasswordResetDialogRequest | null) {
    this._request = value;
    this.visible.set(value !== null);
    if (value !== null) {
      this.reason.set('');
      this.banner.set('');
      this.fieldErrors.set({});
      this.detail.set(null);
      this.loadRequests.next({ id: value.membershipId, keepReason: false });
    }
  }
  get request(): PasswordResetDialogRequest | null { return this._request; }

  readonly visible = signal(false);
  readonly detail = signal<MemberDetail | null>(null);
  readonly detailLoading = signal(false);
  readonly saving = signal(false);
  readonly banner = signal('');
  readonly fieldErrors = signal<Record<string, string>>({});
  readonly reason = signal('');

  private readonly loadRequests = new Subject<{ id: string; keepReason: boolean }>();

  readonly displayName = computed(() =>
    this.detail()?.fullName || this._request?.displayName || '');
  /** Email đã che: ưu tiên chi tiết mới nạp, chưa có thì dùng dòng danh bạ. */
  readonly maskedEmail = computed(() =>
    maskEmail(this.detail()?.email || this._request?.email));
  readonly badge = computed(() => {
    const detail = this.detail();
    return detail === null ? null : accountStatusBadge({
      status: detail.status,
      statusOrigin: detail.statusOrigin,
      suspendedUntil: detail.suspendedUntil,
    });
  });
  readonly notActive = computed(() => {
    const detail = this.detail();
    return detail !== null && detail.status !== 'ACTIVE';
  });
  readonly activeOnlyTooltip = PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP;
  readonly confirmDisabled = computed(() => {
    if (this.detailLoading() || this.detail() === null || this.saving()) return true;
    if (this.notActive()) return true;
    return !isValidPasswordResetReason(this.reason());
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

  reloadDetail(): void {
    if (this._request) {
      this.loadRequests.next({ id: this._request.membershipId, keepReason: true });
    }
  }

  confirm(): void {
    const detail = this.detail();
    if (!detail || this.confirmDisabled()) return;
    this.saving.set(true);
    this.banner.set('');
    this.fieldErrors.set({});
    this.api.resetPassword(detail.membershipId, this.reason().trim())
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: result => {
          this.saving.set(false);
          this.visible.set(false);
          this.sent.emit(result);
          this.closed.emit();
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

  /** Mọi lỗi đều giữ nguyên lý do đã nhập để sửa/gửi lại. */
  private handleWriteError(error: unknown): void {
    const code = error instanceof HttpErrorResponse
      ? (error.error as { status?: string } | null)?.status ?? '' : '';
    switch (code) {
      case 'MEMBER_REASON_REQUIRED':
        this.fieldErrors.set({ reason: 'Lý do là bắt buộc (1..500 ký tự).' }); return;
      case 'MEMBER_SELF_ACTION_DENIED':
        this.banner.set('Không tự đặt lại mật khẩu tài khoản của chính mình qua màn hình này.');
        return;
      case 'MEMBER_SYSTEM_ADMIN_PROTECTED':
        this.banner.set('Không đặt lại mật khẩu được cho tài khoản System Admin đang hoạt động.');
        return;
      case 'MEMBER_NOT_FOUND':
        this.banner.set('Member không còn tồn tại.'); return;
      case 'MEMBER_STATUS_CONFLICT':
        this.banner.set('Tài khoản không còn ở trạng thái hoạt động (ACTIVE), '
          + 'chi tiết đã được nạp lại. ' + PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP);
        this.reloadDetail();
        return;
      case 'MEMBER_EMAIL_MISSING':
        this.banner.set('Member chưa có email nên không gửi được mail đặt lại mật khẩu.');
        return;
      case 'KEYCLOAK_USER_NOT_FOUND':
        this.banner.set('Không tìm thấy tài khoản đăng nhập tương ứng của member.');
        return;
      default:
        this.banner.set(this.describeError(error));
    }
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      const retryAt = this.retryAtOf(error);
      if (error.status === 429) {
        return 'Đã gửi mail đặt lại mật khẩu quá nhiều lần trong thời gian ngắn.'
          + (retryAt ? ' Hãy thử lại sau ' + retryAt + ' (giờ Việt Nam).' : ' Hãy thử lại sau.');
      }
      if (error.status === 403) {
        return 'Không đủ quyền đặt lại mật khẩu member (403). '
          + 'Thao tác này cần SYSTEM_MEMBER_PASSWORD_RESET.';
      }
      if (error.status === 400) return 'Yêu cầu không hợp lệ (400), kiểm tra lại lý do.';
      if (error.status === 404) return 'Member không còn tồn tại (404).';
      if (error.status === 409) {
        return 'Không đặt lại được mật khẩu ở trạng thái hiện tại (409). '
          + PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP;
      }
      if (error.status === 502) {
        return 'Hệ thống đăng nhập trả lỗi (502); mail có thể đã được gửi. '
          + 'Hãy nhờ member kiểm tra hộp thư trước khi gửi lại.';
      }
      if (error.status === 503) {
        return 'Dịch vụ đặt lại mật khẩu tạm thời chưa sẵn sàng (503).'
          + (retryAt ? ' Hãy thử lại sau ' + retryAt + ' (giờ Việt Nam).' : ' Hãy thử lại sau.');
      }
      if (error.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (error.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + error.status + ').';
    }
    return 'Không xác minh được dữ liệu.';
  }

  /** retryAt từ details của body lỗi, dự phòng header Retry-After (giây). */
  private retryAtOf(error: HttpErrorResponse): string {
    const details = (error.error as { details?: { retryAt?: string } } | null)?.details;
    const fromBody = formatRetryAt(details?.retryAt);
    if (fromBody) return fromBody;
    const retryAfter = Number(error.headers?.get('Retry-After'));
    if (Number.isFinite(retryAfter) && retryAfter > 0) {
      return formatRetryAt(new Date(Date.now() + retryAfter * 1000));
    }
    return '';
  }
}
