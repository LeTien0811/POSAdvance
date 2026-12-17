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
const CASHBOOK_INTENT_STORAGE_PREFIX = 'posadvance_cashbook_intent:';
// Khóa cũ không gắn actor/Merchant (trước REVIEW-17): không được dùng lại
// dưới ngữ cảnh khác, xử lý riêng trong cashbook().
const LEGACY_CASHBOOK_INTENT_STORAGE_KEY = 'posadvance_cashbook_intent';
const TRANSFER_INTENT_STORAGE_PREFIX = 'posadvance_transfer_intent:';

interface CashbookIntent {
  merchantId: string;
  membershipId: string;
  fingerprint: string;
  idempotencyKey: string;
  // Đã từng có lần thử mơ hồ (mạng/timeout/5xx hoặc khôi phục sau tải lại trang):
  // 4xx sau đó không chứng minh lần thử trước chưa ghi, nên không tự xóa bằng chứng.
  ambiguousAttempt?: boolean;
}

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
 * không làm ghi trùng movement. Intent gắn merchantId + membershipId của
 * WorkingContext và lưu theo scope đó, nên đổi Merchant/người dùng không
 * dùng nhầm key của ngữ cảnh khác. Khi intent chưa dứt điểm, chứng từ khác
 * nội dung bị chặn thay vì ghi đè intent cũ làm mất key.
 */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './money-accounts.page.html',
  styleUrls: ['../../../../../../shared/styles/operation-management.scss'],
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
  private cashbookIntent: CashbookIntent | null = null;
  // Có intent chưa rõ kết quả trong đúng scope hiện tại: UI cảnh báo và
  // chặn ghi chứng từ khác nội dung cho tới khi intent được giải quyết.
  readonly hasUnresolvedCashbookIntent = signal(false);
  readonly cashbookNeedsAcknowledge = signal(false);

  // Form chuyển tiền giữa hai tài khoản của Merchant (MoneyService.transfer).
  transferFromId = '';
  transferToId = '';
  transferAmount: number | null = null;
  transferFee: number | null = 0;
  private transferIntent: CashbookIntent | null = null;
  readonly hasUnresolvedTransferIntent = signal(false);
  readonly transferNeedsAcknowledge = signal(false);

  constructor() { queueMicrotask(() => this.load()); }

  load(): void {
    if (!this.allowed()) return;
    // Khôi phục cảnh báo intent chưa dứt điểm của đúng scope hiện tại;
    // intent của Merchant/người dùng khác vẫn nằm riêng trong storage.
    const merchantId = this.auth.merchantId();
    const membershipId = this.auth.membershipId();
    if (merchantId && membershipId
        && !(this.cashbookIntent?.merchantId === merchantId
          && this.cashbookIntent?.membershipId === membershipId)) {
      // Không ghi đè intent trong bộ nhớ (storage có thể không khả dụng).
      this.cashbookIntent = this.restoreCashbookIntent(merchantId, membershipId);
      this.hasUnresolvedCashbookIntent.set(!!this.cashbookIntent);
    }
    this.error.set(null); this.loading.set(true);
    this.api.listAccounts()
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: rows => {
          this.rows.set(rows ?? []);
          if (!this.cashbookAccountId && rows?.length) this.cashbookAccountId = rows[0].id;
          if (!this.transferFromId && rows?.length) this.transferFromId = rows[0].id;
          if (!this.transferToId && rows && rows.length > 1) this.transferToId = rows[1].id;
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
    // Intent phải gắn actor + Merchant của WorkingContext hiện tại; thiếu
    // scope thì fail-closed, không ghi sổ với intent không rõ chủ.
    const merchantId = this.auth.merchantId();
    const membershipId = this.auth.membershipId();
    if (!merchantId || !membershipId) {
      this.error.set('Chưa xác định được Merchant/người dùng của ngữ cảnh hiện tại nên chưa ghi sổ quỹ. Tải lại trang hoặc chọn lại ngữ cảnh rồi thử lại.');
      return;
    }
    if (this.discardLegacyCashbookIntent()) {
      this.error.set('Có chứng từ sổ quỹ cũ chưa rõ kết quả và không gắn Merchant/người dùng. Kiểm tra số dư/lịch sử tài khoản trước, rồi bấm ghi lại nếu chưa được ghi.');
      return;
    }
    const existing = this.cashbookIntent?.merchantId === merchantId
        && this.cashbookIntent?.membershipId === membershipId
      ? this.cashbookIntent
      : this.restoreCashbookIntent(merchantId, membershipId);
    if (existing && existing.fingerprint !== fingerprint) {
      // Không ghi đè intent chưa dứt điểm bằng chứng từ khác: key cũ sẽ mất
      // và retry chứng từ cũ sau đó có thể ghi trùng. Chỉ retry nguyên nội
      // dung cũ để nhận kết quả dứt điểm (duplicate hoặc từ chối 4xx).
      this.cashbookIntent = existing;
      this.hasUnresolvedCashbookIntent.set(true);
      this.error.set('Còn chứng từ sổ quỹ trước chưa rõ kết quả. Ghi lại nguyên nội dung cũ (tài khoản, chiều, số tiền, ghi chú) để xác nhận, không ghi chứng từ khác trước khi rõ kết quả.');
      return;
    }
    this.cashbookIntent = existing ?? {
      merchantId, membershipId, fingerprint,
      idempotencyKey: `cashbook-${crypto.randomUUID()}`,
    };
    const intent = this.cashbookIntent;
    this.hasUnresolvedCashbookIntent.set(true);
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
          // ghi trùng, chứng từ khác nội dung bị chặn cho tới khi intent này rõ kết quả.
          const status = err?.status ?? 0;
          const definitiveRejection = status >= 400 && status < 500 && status !== 408 && status !== 429;
          if (!definitiveRejection) { intent.ambiguousAttempt = true; this.persistCashbookIntent(intent); }
          // 4xx chỉ dứt điểm khi chưa từng mơ hồ; nếu đã mơ hồ, lần thử trước
          // có thể đã ghi nên giữ bằng chứng tới khi người dùng kiểm tra và xác nhận.
          const needsAck = definitiveRejection && !!intent.ambiguousAttempt;
          if (definitiveRejection && !needsAck && this.cashbookIntent === intent) this.clearCashbookIntent();
          if (needsAck) this.cashbookNeedsAcknowledge.set(true);
          this.error.set(needsAck
            ? 'Lần thử lại bị từ chối, nhưng lần thử trước chưa rõ kết quả nên chưa thể kết luận chưa ghi. Kiểm tra số dư/lịch sử tài khoản. Bấm Kiểm tra kết quả trên máy chủ để xác nhận.'
            : definitiveRejection
            ? 'Không ghi được sổ quỹ. Kiểm tra quyền PAYMENT_OPERATION, số dư và số tiền rồi thử lại.'
            : 'Chưa rõ kết quả ghi sổ quỹ do lỗi kết nối hoặc máy chủ. Bấm ghi lại với nguyên nội dung để kiểm tra trùng, không đổi số tiền/ghi chú trước khi rõ kết quả.');
        },
      });
  }

  /**
   * Chuyển tiền giữa hai tài khoản; cùng cơ chế intent như sổ quỹ: key gắn
   * payload + scope merchant/membership, retry lỗi mơ hồ dùng lại key,
   * chứng từ khác bị chặn khi intent chưa dứt điểm. Phí >= 0 theo contract.
   */
  transfer(): void {
    if (!this.canCashbook() || this.saving() || !this.transferFromId || !this.transferToId
        || this.transferFromId === this.transferToId
        || this.transferAmount == null || !(this.transferAmount > 0)
        || this.transferFee == null || this.transferFee < 0) return;
    const payload = {
      fromAccountId: this.transferFromId, toAccountId: this.transferToId,
      amount: this.transferAmount, fee: this.transferFee, currency: 'VND',
    };
    const fingerprint = JSON.stringify(payload);
    const merchantId = this.auth.merchantId();
    const membershipId = this.auth.membershipId();
    if (!merchantId || !membershipId) {
      this.error.set('Chưa xác định được Merchant/người dùng của ngữ cảnh hiện tại nên chưa chuyển tiền.');
      return;
    }
    const existing = this.transferIntent?.merchantId === merchantId
        && this.transferIntent?.membershipId === membershipId
      ? this.transferIntent : this.restoreIntent(TRANSFER_INTENT_STORAGE_PREFIX, 'transfer-', merchantId, membershipId);
    if (existing && existing.fingerprint !== fingerprint) {
      this.transferIntent = existing;
      this.hasUnresolvedTransferIntent.set(true);
      this.error.set('Còn lệnh chuyển tiền trước chưa rõ kết quả. Gửi lại nguyên nội dung cũ để xác nhận, không chuyển chứng từ khác trước khi rõ kết quả.');
      return;
    }
    this.transferIntent = existing ?? {
      merchantId, membershipId, fingerprint,
      idempotencyKey: `transfer-${crypto.randomUUID()}`,
    };
    const intent = this.transferIntent;
    this.hasUnresolvedTransferIntent.set(true);
    try {
      sessionStorage.setItem(`${TRANSFER_INTENT_STORAGE_PREFIX}${merchantId}:${membershipId}`, JSON.stringify(intent));
    } catch { /* intent trong bộ nhớ vẫn giữ key */ }
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.transfer({ ...payload, idempotencyKey: intent.idempotencyKey })
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          if (this.transferIntent === intent) this.clearTransferIntent();
          this.transferAmount = null; this.transferFee = 0;
          this.notice.set('Đã chuyển tiền giữa hai tài khoản và cập nhật số dư.');
          this.load();
        },
        error: (err: { status?: number }) => {
          const status = err?.status ?? 0;
          const definitive = status >= 400 && status < 500 && status !== 408 && status !== 429;
          if (!definitive) {
            intent.ambiguousAttempt = true;
            try { sessionStorage.setItem(`${TRANSFER_INTENT_STORAGE_PREFIX}${intent.merchantId}:${intent.membershipId}`, JSON.stringify(intent)); } catch { /* giữ trong bộ nhớ */ }
          }
          const needsAck = definitive && !!intent.ambiguousAttempt;
          if (definitive && !needsAck && this.transferIntent === intent) this.clearTransferIntent();
          if (needsAck) this.transferNeedsAcknowledge.set(true);
          this.error.set(needsAck
            ? 'Lần thử lại bị từ chối, nhưng lần thử trước chưa rõ kết quả nên chưa thể kết luận chưa chuyển. Kiểm tra số dư/lịch sử hai tài khoản. Bấm Kiểm tra kết quả trên máy chủ để xác nhận.'
            : definitive
            ? 'Không chuyển được tiền. Kiểm tra quyền PAYMENT_OPERATION, số dư tài khoản nguồn và số tiền/phí.'
            : 'Chưa rõ kết quả chuyển tiền do lỗi kết nối hoặc máy chủ. Gửi lại nguyên nội dung để kiểm tra trùng, không đổi số tiền trước khi rõ kết quả.');
        },
      });
  }

  /** BCR-01 Option A: tra cứu kết quả authoritative theo idempotencyKey thay vì bỏ intent. */
  checkCashbookOutcome(): void {
    const intent = this.cashbookIntent
      ?? (() => { const m=this.auth.merchantId(), u=this.auth.membershipId();
        return m && u ? this.restoreCashbookIntent(m,u) : null; })();
    if (!intent || this.saving()) return;
    this.cashbookIntent = intent; this.saving.set(true); this.error.set(null);
    this.api.outcome(intent.idempotencyKey)
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          if (r.status === 'COMMITTED') {
            this.clearCashbookIntent();
            this.notice.set('Máy chủ xác nhận chứng từ sổ quỹ đã được ghi. Có thể ghi chứng từ mới.');
            this.load();
          } else {
            this.error.set('Máy chủ chưa tìm thấy chứng từ theo khóa này; điều này không chứng minh chưa ghi. Ghi lại nguyên nội dung cũ với cùng khóa là an toàn (trùng sẽ báo duplicate), không ghi chứng từ khác.');
          }
        },
        error: () => this.error.set('Chưa tra cứu được kết quả chứng từ. Giữ nguyên nội dung và thử tra cứu lại.'),
      });
  }

  checkTransferOutcome(): void {
    const intent = this.transferIntent
      ?? (() => { const m=this.auth.merchantId(), u=this.auth.membershipId();
        return m && u ? this.restoreIntent(TRANSFER_INTENT_STORAGE_PREFIX,'transfer-',m,u) : null; })();
    if (!intent || this.saving()) return;
    this.transferIntent = intent; this.saving.set(true); this.error.set(null);
    this.api.outcome(intent.idempotencyKey)
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          if (r.status === 'COMMITTED') {
            this.clearTransferIntent();
            this.notice.set('Máy chủ xác nhận lệnh chuyển tiền đã được ghi. Có thể chuyển chứng từ mới.');
            this.load();
          } else {
            this.error.set('Máy chủ chưa tìm thấy lệnh theo khóa này; điều này không chứng minh chưa chuyển. Gửi lại nguyên nội dung cũ với cùng khóa là an toàn, không chuyển chứng từ khác.');
          }
        },
        error: () => this.error.set('Chưa tra cứu được kết quả lệnh chuyển tiền. Giữ nguyên nội dung và thử tra cứu lại.'),
      });
  }

  private restoreIntent(prefix: string, keyPrefix: string, merchantId: string, membershipId: string): CashbookIntent | null {
    try {
      const raw = sessionStorage.getItem(`${prefix}${merchantId}:${membershipId}`);
      if (!raw) return null;
      const intent = JSON.parse(raw) as Partial<CashbookIntent>;
      return intent.merchantId === merchantId && intent.membershipId === membershipId
        && typeof intent.fingerprint === 'string'
        && typeof intent.idempotencyKey === 'string'
        && intent.idempotencyKey.startsWith(keyPrefix)
        ? { ...(intent as CashbookIntent), ambiguousAttempt: intent.ambiguousAttempt ?? true } : null;
    } catch { return null; }
  }

  private clearTransferIntent(): void {
    const intent = this.transferIntent;
    this.transferIntent = null;
    this.hasUnresolvedTransferIntent.set(false);
    this.transferNeedsAcknowledge.set(false);
    if (!intent) return;
    try {
      sessionStorage.removeItem(`${TRANSFER_INTENT_STORAGE_PREFIX}${intent.merchantId}:${intent.membershipId}`);
    } catch { /* Không chặn luồng chính. */ }
  }

  private cashbookIntentStorageKey(merchantId: string, membershipId: string): string {
    return `${CASHBOOK_INTENT_STORAGE_PREFIX}${merchantId}:${membershipId}`;
  }

  private persistCashbookIntent(intent: CashbookIntent): void {
    try {
      sessionStorage.setItem(
        this.cashbookIntentStorageKey(intent.merchantId, intent.membershipId),
        JSON.stringify(intent));
    } catch { /* Storage không khả dụng: intent trong bộ nhớ vẫn giữ key cho retry cùng phiên trang. */ }
  }

  private restoreCashbookIntent(merchantId: string, membershipId: string): CashbookIntent | null {
    try {
      const raw = sessionStorage.getItem(this.cashbookIntentStorageKey(merchantId, membershipId));
      if (!raw) return null;
      const intent = JSON.parse(raw) as Partial<CashbookIntent>;
      // Scope trong bản lưu phải khớp đúng actor/Merchant hiện tại; lệch
      // scope coi như không có intent của ngữ cảnh này, không dùng key lạ.
      return intent.merchantId === merchantId && intent.membershipId === membershipId
        && typeof intent.fingerprint === 'string'
        && typeof intent.idempotencyKey === 'string'
        && intent.idempotencyKey.startsWith('cashbook-')
        ? { ...(intent as CashbookIntent), ambiguousAttempt: intent.ambiguousAttempt ?? true } : null;
    } catch { return null; }
  }

  private discardLegacyCashbookIntent(): boolean {
    try {
      if (!sessionStorage.getItem(LEGACY_CASHBOOK_INTENT_STORAGE_KEY)) return false;
      sessionStorage.removeItem(LEGACY_CASHBOOK_INTENT_STORAGE_KEY);
      return true;
    } catch { return false; }
  }

  private clearCashbookIntent(): void {
    const intent = this.cashbookIntent;
    this.cashbookIntent = null;
    this.hasUnresolvedCashbookIntent.set(false);
    this.cashbookNeedsAcknowledge.set(false);
    if (!intent) return;
    try {
      sessionStorage.removeItem(
        this.cashbookIntentStorageKey(intent.merchantId, intent.membershipId));
    } catch { /* Không chặn luồng chính. */ }
  }

  typeLabel(type: string): string {
    return { CASH: 'Tiền mặt', BANK: 'Ngân hàng', E_WALLET: 'Ví điện tử', OTHER: 'Khác' }[type] ?? type;
  }
}
