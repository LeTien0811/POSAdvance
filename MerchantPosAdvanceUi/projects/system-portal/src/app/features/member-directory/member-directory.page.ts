import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { MenuItem } from 'primeng/api';
import { MenuModule } from 'primeng/menu';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import {
  AccountStatusAction, AccountStatusBadge, AccountStatusSnapshot,
  ACCOUNT_STATUS_ACTION_LABEL, accountStatusBadge, validAccountStatusActions,
} from './account-status.util';
import {
  AccountStatusDialogComponent, AccountStatusDialogRequest,
} from './account-status-dialog/account-status-dialog';
import {
  MemberDirectoryApi, MemberDirectoryItem, PasswordResetResult,
} from './member-directory.api';
import {
  PasswordResetDialogComponent, PasswordResetDialogRequest,
} from './password-reset-dialog/password-reset-dialog';
import {
  PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP, PASSWORD_RESET_LABEL,
  passwordResetMenuDisabled,
} from './password-reset.util';
import { BasicInfoDialogComponent } from './basic-info-dialog/basic-info-dialog';

/**
 * Logic view thư mục member phẳng: lọc cấp Group/Merchant/Store,
 * trạng thái, tìm kiếm và sắp xếp phía Backend, phân trang lazy.
 * HTML/CSS/API tách file riêng như các feature System Portal khác.
 */
@Component({
  selector: 'app-member-directory-page',
  standalone: true,
  imports: [FormsModule, TableModule, MenuModule, BasicInfoDialogComponent,
    AccountStatusDialogComponent, PasswordResetDialogComponent],
  templateUrl: './member-directory.page.html',
  styleUrls: ['./member-directory.page.css'],
})
export class MemberDirectoryPageComponent {
  private readonly api = inject(MemberDirectoryApi);
  private readonly destroyRef = inject(DestroyRef);

  readonly level = signal('ALL');
  readonly status = signal('');
  readonly sort = signal('group');
  readonly direction = signal('asc');
  searchText = '';
  readonly rows = signal<readonly MemberDirectoryItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  /** memberId danh bạ chính là membershipId cho endpoint chi tiết MB-03. */
  readonly editingMemberId = signal<string | null>(null);
  readonly accountStatusRequest = signal<AccountStatusDialogRequest | null>(null);
  readonly accountStatusMenuItems = signal<MenuItem[]>([]);
  readonly passwordResetRequest = signal<PasswordResetDialogRequest | null>(null);
  /** Banner thành công sau khi gửi mail đặt lại mật khẩu. */
  readonly passwordResetMessage = signal('');
  /**
   * Trạng thái tài khoản đã biết theo membershipId. Danh bạ hiện chỉ trả
   * WorkingStatus, chưa trả status/statusOrigin/suspendedUntil của tài
   * khoản, nên badge/menu chỉ chính xác sau khi dialog nạp GET chi tiết
   * (hoặc khi Backend bổ sung các trường optional vào danh bạ).
   */
  private readonly knownAccountStatus =
    signal<Readonly<Record<string, AccountStatusSnapshot>>>({});

  private readonly loadRequests = new Subject<void>();

  constructor() {
    this.watchLoadRequests();
    this.load();
  }

  load(): void {
    this.loadRequests.next();
  }

  /** Đổi bộ lọc/sắp xếp thì về trang đầu và hủy request cũ bằng switchMap. */
  applyFilters(): void {
    this.page.set(0);
    this.load();
  }

  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(() => {
        this.loading.set(true);
        this.error.set('');
      }),
      switchMap(() => this.api.list(this.level(), this.searchText, this.status(),
        this.sort(), this.direction(), this.page(), this.size()).pipe(
        map(page => ({ page, error: null as unknown })),
        catchError(error => of({ page: null, error })),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        this.error.set(this.describeError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  /** Guard chống bắn đúp: event render đầu page/size chưa đổi thì bỏ qua. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  /** Snapshot tài khoản của dòng: ưu tiên dữ liệu danh bạ nếu Backend trả. */
  accountSnapshot(row: MemberDirectoryItem): AccountStatusSnapshot | null {
    if (row.accountStatus) {
      return {
        status: row.accountStatus,
        statusOrigin: row.statusOrigin ?? null,
        suspendedUntil: row.suspendedUntil ?? null,
      };
    }
    if (row.statusOrigin === 'ADMIN_LOCK') {
      return { status: 'INACTIVE', statusOrigin: row.statusOrigin, suspendedUntil: null };
    }
    if (row.suspendedUntil) {
      return { status: 'SUSPENDED', statusOrigin: row.statusOrigin ?? null,
        suspendedUntil: row.suspendedUntil };
    }
    return this.knownAccountStatus()[row.memberId] ?? null;
  }

  accountBadge(row: MemberDirectoryItem): AccountStatusBadge | null {
    return accountStatusBadge(this.accountSnapshot(row));
  }

  /**
   * Menu thao tác trạng thái tài khoản: đã biết trạng thái thì chỉ hiện
   * hành động hợp lệ; chưa biết thì hiện đủ bốn và dialog kiểm tra lại
   * theo GET chi tiết mới nạp trước khi cho xác nhận.
   */
  openAccountStatusMenu(row: MemberDirectoryItem): void {
    const snapshot = this.accountSnapshot(row);
    const actions: readonly AccountStatusAction[] = snapshot === null
      ? ['LOCK', 'UNLOCK', 'SUSPEND', 'UNSUSPEND']
      : validAccountStatusActions(snapshot);
    const resetDisabled = passwordResetMenuDisabled(snapshot);
    this.accountStatusMenuItems.set([
      ...actions.map(action => ({
        label: ACCOUNT_STATUS_ACTION_LABEL[action],
        command: () => this.accountStatusRequest.set(
          { membershipId: row.memberId, action }),
      })),
      { separator: true },
      {
        label: PASSWORD_RESET_LABEL,
        disabled: resetDisabled,
        tooltip: resetDisabled ? PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP : undefined,
        title: resetDisabled ? PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP : undefined,
        command: () => {
          this.passwordResetMessage.set('');
          this.passwordResetRequest.set({
            membershipId: row.memberId,
            displayName: row.displayName || row.memberId,
            email: row.email,
          });
        },
      },
    ]);
  }

  onPasswordResetSent(result: PasswordResetResult): void {
    this.passwordResetMessage.set(
      'Đã gửi mail đặt lại mật khẩu tới ' + result.maskedEmail + '.');
  }

  onAccountStatusKnown(event: {
    membershipId: string; snapshot: AccountStatusSnapshot;
  }): void {
    this.knownAccountStatus.update(current => ({
      ...current, [event.membershipId]: event.snapshot,
    }));
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) return 'Không đủ quyền xem thư mục member hệ thống (403).';
      if (error.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (error.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + error.status + ').';
    }
    return 'Không xác minh được dữ liệu.';
  }
}
