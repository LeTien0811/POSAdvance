import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule, registerLocaleData } from '@angular/common';
import localeVi from '@angular/common/locales/vi';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { MoneyAccount, MoneyAccountType, MoneyService } from '../../../../../../core/services/finance/money.service';

registerLocaleData(localeVi);

/**
 * Tài khoản tiền (DEC-11): MoneyService/MoneyController đã có nhưng chưa có
 * màn hình sử dụng. Đọc bằng PAYMENT_DIRECTORY, tạo tài khoản bằng
 * PAYMENT_CONFIGURATION, ghi sổ quỹ thủ công bằng PAYMENT_OPERATION — khớp
 * @RequirePermission phía server; UI gate chỉ để ẩn thao tác, server vẫn chặn.
 * Merchant lấy từ WorkingContext phía server, không gửi merchantId.
 * Số dư chỉ thay đổi qua movement phía server, màn hình không sửa số dư.
 * Mỗi chứng từ sổ quỹ sinh một idempotencyKey duy nhất để retry không ghi trùng.
 */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './money-accounts.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MoneyAccountsPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(MoneyService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY));
  readonly canCreate = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_CONFIGURATION));
  readonly canCashbook = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_OPERATION));
  readonly rows = signal<MoneyAccount[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  // Form tạo tài khoản; tiền tệ mặc định VND theo vận hành SME Việt Nam.
  newType: MoneyAccountType = 'CASH';
  newName = '';
  newProvider = '';

  // Form sổ quỹ thủ công cho tài khoản đang chọn.
  cashbookAccountId = '';
  direction: 'IN' | 'OUT' = 'IN';
  amount: number | null = null;
  note = '';

  constructor() { queueMicrotask(() => this.load()); }

  load(): void {
    if (!this.allowed()) return;
    this.error.set(null); this.loading.set(true);
    this.api.listAccounts()
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => {
          this.rows.set(rows ?? []);
          if (!this.cashbookAccountId && rows?.length) this.cashbookAccountId = rows[0].id;
        },
        error: () => {
          this.rows.set([]);
          this.error.set('Không tải được danh sách tài khoản tiền. Kiểm tra quyền PAYMENT_DIRECTORY và ngữ cảnh Merchant; không suy diễn là chưa có tài khoản nào.');
        },
      });
  }

  create(): void {
    if (!this.canCreate() || this.saving() || !this.newName.trim()) return;
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.createAccount({
      type: this.newType, name: this.newName.trim(), currency: 'VND',
      provider: this.newProvider.trim() || undefined,
    }).pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => { this.newName = ''; this.newProvider = ''; this.notice.set('Đã tạo tài khoản tiền.'); this.load(); },
        error: () => this.error.set('Không tạo được tài khoản tiền. Kiểm tra quyền PAYMENT_CONFIGURATION và thông tin đã nhập.'),
      });
  }

  /** Ghi thu/chi thủ công; số tiền phải dương, chiều IN/OUT quyết định dấu phía server. */
  cashbook(): void {
    if (!this.canCashbook() || this.saving() || !this.cashbookAccountId
        || this.amount == null || !(this.amount > 0)) return;
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.cashbook({
      accountId: this.cashbookAccountId, direction: this.direction,
      amount: this.amount, currency: 'VND',
      idempotencyKey: `cashbook-${crypto.randomUUID()}`,
      note: this.note.trim() || undefined,
    }).pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          this.amount = null; this.note = '';
          this.notice.set(r.duplicate
            ? 'Chứng từ đã được ghi trước đó, không ghi trùng.'
            : 'Đã ghi sổ quỹ và cập nhật số dư tài khoản.');
          this.load();
        },
        error: () => this.error.set('Không ghi được sổ quỹ. Kiểm tra quyền PAYMENT_OPERATION, số dư và số tiền; không tự ghi lại bằng khóa mới nếu chưa rõ kết quả.'),
      });
  }

  typeLabel(type: string): string {
    return { CASH: 'Tiền mặt', BANK: 'Ngân hàng', E_WALLET: 'Ví điện tử', OTHER: 'Khác' }[type] ?? type;
  }
}
