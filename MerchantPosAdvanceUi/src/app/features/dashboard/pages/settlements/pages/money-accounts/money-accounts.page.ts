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

// Khóa sessionStorage của intent sổ quỹ chưa rõ kết quả, theo pattern
// PosService checkout attempt: lưu trước khi gọi HTTP để mất response,
// chuyển trang lỗi kết nối hay tải lại trang vẫn giữ đúng key cũ.
const CASHBOOK_INTENT_STORAGE_KEY = 'posadvance_cashbook_intent';

/**
 * Tài khoản tiền (DEC-11): MoneyService/MoneyController đã có nhưng chưa có
 * màn hình sử dụng. Đọc bằng PAYMENT_DIRECTORY, tạo tài khoản bằng
 * PAYMENT_CONFIGURATION, ghi sổ quỹ thủ công bằng PAYMENT_OPERATION — khớp
 * @RequirePermission phía server; UI gate chỉ để ẩn thao tác, server vẫn chặn.
 * Merchant lấy từ WorkingContext phía server, không gửi merchantId.
 * Số dư chỉ thay đổi qua movement phía server, màn hình không sửa số dư.
 * IdempotencyKey gắn với một ý định ghi sổ (intent) gồm toàn bộ payload:
 * giữ nguyên key khi retry cùng payload cho tới khi có kết quả dứt điểm
 * (thành công, kể cả duplicate, hoặc server từ chối 4xx), để lỗi mạng/timeout
 * không làm ghi trùng movement. Đổi bất kỳ trường payload nào là intent mới
 * và phải sinh key mới, tránh server coi là trùng của chứng từ khác nội dung.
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

  // Intent sổ quỹ đang chờ kết quả dứt điểm: fingerprint của payload và key
  // tương ứng. Chỉ xóa khi server đã trả lời dứt điểm; lỗi mơ hồ (mạng,
  // timeout, 5xx) giữ nguyên để lần bấm lại dùng đúng key cũ.
  private cashbookIntent: { fingerprint: string; idempotencyKey: string } | null = null;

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

  /**
   * Ghi thu/chi thủ công; số tiền phải dương, chiều IN/OUT quyết định dấu phía server.
   * Retry cùng payload dùng lại key của intent; đổi payload sinh key mới.
   */
  cashbook(): void {
    if (!this.canCashbook() || this.saving() || !this.cashbookAccountId
        || this.amount == null || !(this.amount > 0)) return;
    const payload = {
      accountId: this.cashbookAccountId, direction: this.direction,
      amount: this.amount, currency: 'VND',
      note: this.note.trim() || undefined,
    };
    const fingerprint = JSON.stringify(payload);
    if (!this.cashbookIntent) this.cashbookIntent = this.restoreCashbookIntent();
    if (this.cashbookIntent?.fingerprint !== fingerprint) {
      this.cashbookIntent = { fingerprint, idempotencyKey: `cashbook-${crypto.randomUUID()}` };
    }
    const intent = this.cashbookIntent;
    this.persistCashbookIntent(intent);
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.cashbook({ ...payload, idempotencyKey: intent.idempotencyKey })
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          // Kết quả dứt điểm (kể cả duplicate): intent đã xong, lần ghi sau
          // dù cùng nội dung cũng là chứng từ mới với key mới.
          if (this.cashbookIntent === intent) this.clearCashbookIntent();
          this.amount = null; this.note = '';
          this.notice.set(r.duplicate
            ? 'Chứng từ đã được ghi trước đó, không ghi trùng.'
            : 'Đã ghi sổ quỹ và cập nhật số dư tài khoản.');
          this.load();
        },
        error: (err: { status?: number }) => {
          // 4xx (trừ 408 timeout, 429 quá tải) là server từ chối dứt điểm,
          // chưa ghi movement: bỏ intent để sửa thông tin rồi ghi lại.
          // Lỗi mạng (0), 408/429 và 5xx là mơ hồ — server có thể đã ghi —
          // nên giữ key; bấm lại cùng nội dung sẽ nhận duplicate thay vì
          // ghi trùng, còn đổi nội dung thì fingerprint khác và key mới.
          const status = err?.status ?? 0;
          const definitiveRejection = status >= 400 && status < 500 && status !== 408 && status !== 429;
          if (definitiveRejection && this.cashbookIntent === intent) this.clearCashbookIntent();
          this.error.set(definitiveRejection
            ? 'Không ghi được sổ quỹ. Kiểm tra quyền PAYMENT_OPERATION, số dư và số tiền rồi thử lại.'
            : 'Chưa rõ kết quả ghi sổ quỹ do lỗi kết nối hoặc máy chủ. Bấm ghi lại với nguyên nội dung để kiểm tra trùng, không đổi số tiền/ghi chú trước khi rõ kết quả.');
        },
      });
  }

  private persistCashbookIntent(intent: { fingerprint: string; idempotencyKey: string }): void {
    try { sessionStorage.setItem(CASHBOOK_INTENT_STORAGE_KEY, JSON.stringify(intent)); }
    catch { /* Storage không khả dụng: intent trong bộ nhớ vẫn giữ key cho retry cùng phiên trang. */ }
  }

  private restoreCashbookIntent(): { fingerprint: string; idempotencyKey: string } | null {
    try {
      const raw = sessionStorage.getItem(CASHBOOK_INTENT_STORAGE_KEY);
      if (!raw) return null;
      const intent = JSON.parse(raw) as { fingerprint?: unknown; idempotencyKey?: unknown };
      return typeof intent.fingerprint === 'string' && typeof intent.idempotencyKey === 'string'
        && intent.idempotencyKey.startsWith('cashbook-')
        ? { fingerprint: intent.fingerprint, idempotencyKey: intent.idempotencyKey } : null;
    } catch { return null; }
  }

  private clearCashbookIntent(): void {
    this.cashbookIntent = null;
    try { sessionStorage.removeItem(CASHBOOK_INTENT_STORAGE_KEY); } catch { /* Không chặn luồng chính. */ }
  }

  typeLabel(type: string): string {
    return { CASH: 'Tiền mặt', BANK: 'Ngân hàng', E_WALLET: 'Ví điện tử', OTHER: 'Khác' }[type] ?? type;
  }
}
