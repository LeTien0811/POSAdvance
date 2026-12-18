import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { isValidVietnamMobile, normalizePhone } from '../../../core/phone.util';
import { MemberDetail, MemberDirectoryApi } from '../member-directory.api';

/**
 * Modal sửa thông tin cơ bản member (MB-04). Chi tiết nạp mới qua
 * switchMap hủy request cũ; expectedVersion chỉ lấy từ chi tiết.
 * PENDING khóa toàn bộ form, nạp lại thủ công, không polling.
 */
@Component({
  selector: 'app-basic-info-dialog',
  standalone: true,
  imports: [FormsModule, DialogModule],
  templateUrl: './basic-info-dialog.html',
  styleUrls: ['./basic-info-dialog.css'],
})
export class BasicInfoDialogComponent {
  private readonly api = inject(MemberDirectoryApi);
  private readonly destroyRef = inject(DestroyRef);

  @Output() closed = new EventEmitter<void>();
  @Output() saved = new EventEmitter<void>();

  private _membershipId: string | null = null;
  @Input() set membershipId(value: string | null) {
    this._membershipId = value;
    this.visible.set(value !== null);
    if (value !== null) {
      this.reason.set('');
      this.banner.set('');
      this.resultMessage.set('');
      this.fieldErrors.set({});
      this.loadRequests.next({ id: value, keepReason: false });
    }
  }
  get membershipId(): string | null { return this._membershipId; }

  readonly visible = signal(false);
  readonly detail = signal<MemberDetail | null>(null);
  readonly detailLoading = signal(false);
  readonly saving = signal(false);
  readonly banner = signal('');
  readonly resultMessage = signal('');
  readonly fieldErrors = signal<Record<string, string>>({});

  readonly lastName = signal('');
  readonly firstName = signal('');
  readonly phone = signal('');
  readonly reason = signal('');

  private readonly loadRequests = new Subject<{ id: string; keepReason: boolean }>();

  readonly syncStatus = computed(() => this.detail()?.nameSync.status ?? 'NONE');
  readonly isPending = computed(() => this.syncStatus() === 'PENDING');
  readonly isFailed = computed(() => this.syncStatus() === 'FAILED');
  readonly formLocked = computed(() =>
    this.detailLoading() || this.detail() === null || this.saving() || this.isPending());

  /** FAILED: sửa tên khác tên đích thì khóa Retry, tránh retry tên cũ. */
  readonly retryDisabled = computed(() => {
    const sync = this.detail()?.nameSync;
    if (!sync || sync.status !== 'FAILED' || this.saving() || this.detailLoading()) return true;
    if (this.firstName().trim() !== (sync.newFirstName ?? '')
        || this.lastName().trim() !== (sync.newLastName ?? '')) return true;
    const reason = this.reason().trim();
    return reason.length < 1 || reason.length > 500;
  });

  readonly saveDisabled = computed(() => {
    if (this.formLocked()) return true;
    if (!this.lastName().trim() || this.lastName().trim().length > 100) return true;
    if (!this.firstName().trim() || this.firstName().trim().length > 100) return true;
    const phone = normalizePhone(this.phone());
    if (phone !== null && !isValidVietnamMobile(phone)) return true;
    const reason = this.reason().trim();
    return reason.length < 1 || reason.length > 500;
  });

  readonly shortLastError = computed(() => {
    const error = this.detail()?.nameSync.lastError ?? '';
    return error.length > 300 ? error.slice(0, 300) + '…' : error;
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
      if (id !== this._membershipId) return;
      this.detailLoading.set(false);
      if (error !== null || detail === null) {
        this.detail.set(null);
        this.banner.set(this.describeError(error));
        return;
      }
      this.applyDetail(detail, keepReason);
    });
  }

  private applyDetail(detail: MemberDetail, keepReason: boolean): void {
    this.detail.set(detail);
    // FAILED: điền sẵn tên đích để sửa đè; còn lại tên hiện tại.
    if (detail.nameSync.status === 'FAILED') {
      this.firstName.set(detail.nameSync.newFirstName ?? detail.firstName);
      this.lastName.set(detail.nameSync.newLastName ?? detail.lastName);
    } else {
      this.firstName.set(detail.firstName);
      this.lastName.set(detail.lastName);
    }
    this.phone.set(detail.phone ?? '');
    if (!keepReason) this.reason.set('');
    this.fieldErrors.set({});
  }

  reloadStatus(): void {
    if (this._membershipId) this.loadRequests.next({ id: this._membershipId, keepReason: true });
  }

  save(): void {
    const detail = this.detail();
    if (!detail || this.saveDisabled()) return;
    this.saving.set(true);
    this.banner.set('');
    this.resultMessage.set('');
    this.api.updateBasicInfo(detail.membershipId, {
      firstName: this.firstName().trim(),
      lastName: this.lastName().trim(),
      phone: normalizePhone(this.phone()),
      expectedVersion: detail.version,
      reason: this.reason().trim(),
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.saving.set(false);
        const phoneMsg = result.phoneStatus === 'UPDATED'
          ? (normalizePhone(this.phone()) === null
              ? 'Số điện thoại đã gỡ.' : 'Số điện thoại đã cập nhật.')
          : 'Số điện thoại không đổi.';
        const nameMsg = result.nameSyncStatus === 'PENDING'
          ? 'Đã nhận yêu cầu đổi tên, đang đồng bộ.'
          : 'Tên không đổi.';
        this.resultMessage.set(phoneMsg + ' ' + nameMsg);
        this.saved.emit();
        this.reloadStatus();
        this.reason.set('');
      },
      error: error => {
        this.saving.set(false);
        this.handleWriteError(error);
      },
    });
  }

  retry(): void {
    const detail = this.detail();
    const seq = detail?.nameSync.nameChangeSeq;
    if (!detail || seq == null || this.retryDisabled()) return;
    this.saving.set(true);
    this.banner.set('');
    this.api.retryNameSync(detail.membershipId, seq, this.reason().trim())
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.saving.set(false);
          this.resultMessage.set('Đã nhận yêu cầu đồng bộ lại tên, đang đồng bộ.');
          this.saved.emit();
          this.reloadStatus();
          this.reason.set('');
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

  private handleWriteError(error: unknown): void {
    const code = error instanceof HttpErrorResponse
      ? (error.error as { status?: string } | null)?.status ?? '' : '';
    switch (code) {
      case 'MEMBER_REASON_REQUIRED':
        this.fieldErrors.set({ reason: 'Lý do là bắt buộc (1..500 ký tự).' }); return;
      case 'MEMBER_NAME_INVALID':
        this.fieldErrors.set({ name: 'Tên/Họ đệm không hợp lệ (bắt buộc, tối đa 100 ký tự).' }); return;
      case 'MEMBER_PHONE_INVALID':
        this.fieldErrors.set({ phone: 'Số điện thoại không hợp lệ.' }); return;
      case 'MEMBER_PHONE_DUPLICATED':
        this.fieldErrors.set({ phone: 'Số điện thoại đã thuộc về member khác.' }); return;
      case 'MEMBER_SELF_EDIT_DENIED':
        this.banner.set('Không tự sửa thông tin qua màn hình quản trị.'); return;
      case 'MEMBER_SYSTEM_ADMIN_PROTECTED':
        this.banner.set('Không sửa được tài khoản System Admin đang hoạt động.'); return;
      case 'MEMBER_NOT_FOUND':
        this.banner.set('Member không còn tồn tại.'); this.saved.emit(); return;
      case 'MEMBER_VERSION_CONFLICT':
        // Nạp lại hồ sơ nhưng giữ nguyên reason người dùng đã gõ.
        this.banner.set('Dữ liệu hồ sơ đã thay đổi và đã được nạp lại từ Backend, '
          + 'vui lòng kiểm tra lại trước khi lưu tiếp. Lý do đã nhập được giữ nguyên.');
        this.reloadStatus();
        return;
      case 'MEMBER_NAME_SYNC_PENDING':
        this.banner.set('Đang có yêu cầu đổi tên chờ đồng bộ.');
        this.reloadStatus();
        return;
      default:
        if (error instanceof HttpErrorResponse && error.status === 409) {
          this.banner.set('Trạng thái đồng bộ đã thay đổi, dữ liệu đã được nạp lại.');
          this.reloadStatus();
          return;
        }
        this.banner.set(this.describeError(error));
    }
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) return 'Không đủ quyền sửa thông tin member (403).';
      if (error.status === 404) return 'Member không còn tồn tại (404).';
      if (error.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (error.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + error.status + ').';
    }
    return 'Không xác minh được dữ liệu.';
  }
}
