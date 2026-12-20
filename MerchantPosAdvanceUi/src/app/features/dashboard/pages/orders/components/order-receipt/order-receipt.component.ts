import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { OrderReceiptService } from '../../../../../../core/services/orders/order-receipt.service';
import { ReceiptPrintService } from '../../../../../../core/services/orders/receipt-print.service';
import { OrderReceipt } from '../../../../../../shared/interfaces/order-receipt.interface';

const CURRENT_STORE_PRESENTATION_NOTE =
  'Tên và đầu/cuối phiếu dùng cấu hình cửa hàng hiện tại; chưa có snapshot pháp nhân lúc bán.';

const RECEIPT_UNIT_LABELS: Readonly<Record<string, string>> = {
  PIECE: 'cái', EA: 'cái', PCS: 'cái', BOTTLE: 'chai', CAN: 'lon',
  BAG: 'túi', BOX: 'hộp', CASE: 'thùng', PACK: 'gói', SET: 'bộ',
  KG: 'kg', G: 'g', L: 'lít', ML: 'mL', M: 'm', CM: 'cm', HOUR: 'giờ',
};

export function formatReceiptDecimal(value: string): string {
  const parsed = /^([+-]?)(\d+)(?:\.(\d+))?$/.exec(value.trim());
  if (!parsed) return value;
  const [, sign, integer, decimals = ''] = parsed;
  const fraction = decimals.replace(/0+$/, '');
  return sign + integer.replace(/\B(?=(\d{3})+(?!\d))/g, '.') + (fraction ? ',' + fraction : '');
}

export function receiptUnitLabel(unit: string | null): string {
  const value = unit?.trim() || '';
  const key = value.toUpperCase();
  return Object.hasOwn(RECEIPT_UNIT_LABELS, key) ? RECEIPT_UNIT_LABELS[key] : value;
}

@Component({
  selector: 'app-order-receipt',
  standalone: true,
  imports: [CommonModule, DialogModule, SkeletonModule],
  templateUrl: './order-receipt.component.html',
  styleUrl: './order-receipt.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderReceiptComponent {
  readonly orderId = input.required<string>();
  readonly storeId = input.required<string>();
  readonly isOwnOrder = input<boolean>(false);
  // Only the server-confirmed POS success path opts in. The legacy own endpoint
  // retains its narrower PAID+CASH contract for existing callers.
  readonly canonicalPos = input(false);
  readonly orderStatus = input<string | undefined>(undefined);
  readonly paymentMethod = input<string | undefined>(undefined);

  readonly receipt = signal<OrderReceipt | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly previewOpen = signal(false);
  readonly width = signal<58 | 80>(80);

  readonly permissions = PERMISSIONS;
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(OrderReceiptService);
  private readonly printer = inject(ReceiptPrintService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly content = viewChild<ElementRef<HTMLElement>>('receiptContent');
  private request?: Subscription;
  private requestToken = 0;
  private readonly loadedScope = signal<string | null>(null);
  private readonly scopeKey = computed(() => {
    if (!this.auth.ready()) return null;
    const order = this.orderId();
    const store = this.storeId();
    const activeStore = this.auth.context.currentStoreId();
    const actor = this.auth.subjectId?.() || '';
    const member = this.auth.membershipId?.() || '';
    const tenant = this.auth.merchantId?.() || '';
    const domain = this.auth.membershipDomain?.() || '';
    if (!order || !store || (activeStore && activeStore !== store)) return null;
    if (this.canonicalPos() && (!activeStore || !actor || !member || !tenant || !domain)) return null;
    return JSON.stringify([order, store, activeStore, actor, member, tenant, domain, this.canonicalPos()]);
  });
  readonly visibleReceipt = computed(() => this.canViewReceipt() && this.scopeKey()
    && this.loadedScope() === this.scopeKey() ? this.receipt() : null);

  readonly canViewReceipt = computed(() => {
    if (!this.scopeKey()) return false;
    if (this.canonicalPos()) {
      return this.orderStatus() === 'COMPLETED' && (
        this.auth.can(PERMISSIONS.ORDER.RECEIPT) || this.auth.can(PERMISSIONS.ORDER.READ_STORE)
        || (this.isOwnOrder() && this.auth.can(PERMISSIONS.ORDER.READ_OWN))
      );
    }
    // 1. Quản lý có quyền xem biên lai toàn chi nhánh (ORDER_RECEIPT):
    if (this.auth.can(this.permissions.ORDER.RECEIPT)) return true;
    // 2. Thu ngân có capability ORDER_READ_OWN và là đơn của mình:
    // Backend OWN receipt hiện chỉ cho phép Order PAID + CASH.
    const isCashierOwn = this.auth.can(this.permissions.ORDER.READ_OWN) && this.isOwnOrder();
    if (!isCashierOwn) return false;
    const st = this.orderStatus();
    const pm = this.paymentMethod();
    if (st && st !== 'PAID') return false;
    if (pm && pm !== 'CASH') return false;
    return true;
  });

  constructor() {
    effect(() => {
      this.scopeKey();
      this.canViewReceipt();
      this.previewOpen.set(false);
      this.requestToken++;
      this.request?.unsubscribe();
      this.receipt.set(null);
      this.loadedScope.set(null);
      this.loading.set(false);
      this.error.set(null);
      this.notice.set(null);
    });
  }

  preview() {
    if (this.loading() || !this.auth.ready()) return;
    const scope = this.scopeKey();
    if (this.canonicalPos() && (!scope || !this.canViewReceipt())) {
      this.error.set('Bạn chưa có quyền đọc phiếu hoàn tất trong Điểm Kinh Doanh đang chọn.');
      return;
    }
    if (!this.canViewReceipt()) {
      const st = this.orderStatus();
      if (st && (st === 'FULFILLED' || st === 'COMPLETED')) {
        this.error.set(
          `Đơn hàng ở trạng thái ${st}. Tính năng in lại phiếu cho đơn FULFILLED/COMPLETED qua API Thu ngân đang chờ phê duyệt mở rộng từ Chủ sở hữu (Owner).`,
        );
        return;
      }
      this.error.set(
        'Từ chối truy cập: Tài khoản không có quyền xem hoặc in phiếu bán hàng (yêu cầu quyền ORDER_RECEIPT hoặc ORDER_READ_OWN cho đơn PAID và CASH của chính mình).',
      );
      return;
    }
    if (!scope) return;
    const token = ++this.requestToken;
    const stillCurrent = () => token === this.requestToken && scope === this.scopeKey() && this.canViewReceipt();
    const tenant = this.auth.merchantId?.() || null;
    const id = this.orderId();
    const store = this.storeId();
    if (this.auth.context.currentStoreId() && this.auth.context.currentStoreId() !== store) return;
    this.previewOpen.set(true);
    this.loading.set(true);
    this.error.set(null);
    this.receipt.set(null);
    this.notice.set(null);
    this.loadedScope.set(null);

    // Dual-path routing:
    // Nếu có quyền ORDER_RECEIPT: gọi endpoint quản lý /receipt
    // Nếu không có ORDER_RECEIPT nhưng có ORDER_READ_OWN và là đơn của mình: gọi endpoint /own-receipt
    const useOwn = !this.canonicalPos() && this.auth.can(this.permissions.ORDER.READ_OWN) && this.isOwnOrder()
      && this.orderStatus() === 'PAID' && this.paymentMethod() === 'CASH';
    const hasReceiptPermission = this.canonicalPos() || (!useOwn && this.auth.can(this.permissions.ORDER.RECEIPT));
    const receipt$ = hasReceiptPermission ? this.api.get(id) : this.api.getOwnReceipt(id);

    this.request = receipt$
      .pipe(
        finalize(() => { if (token === this.requestToken) this.loading.set(false); }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          if (!stillCurrent()) return;
          if (result.storeId !== store || result.orderId !== id || (tenant && result.merchantId !== tenant)) {
            this.error.set('Phiếu không thuộc cửa hàng/đơn hàng đang chọn.');
            return;
          }
          if (this.canonicalPos() && result.status !== 'COMPLETED') {
            this.error.set('Máy chủ chưa xác nhận đơn POS đã hoàn tất.');
            return;
          }
          this.receipt.set(result);
          this.loadedScope.set(scope);
        },
        error: (err) => {
          if (!stillCurrent()) return;
          if (err?.status === 401) {
            this.error.set('Phiên làm việc đã hết hạn hoặc không hợp lệ (401 Unauthorized). Vui lòng đăng nhập lại.');
          } else if (err?.status === 403) {
            this.error.set('Từ chối truy cập (403): Bạn không có quyền lấy phiếu cho đơn hàng này.');
          } else if (err?.status === 404) {
            this.error.set(
              hasReceiptPermission
                ? 'Không tìm thấy dữ liệu phiếu bán hàng cho đơn này từ máy chủ (404 Not Found).'
                : 'Tính năng in phiếu riêng (own-receipt) chưa sẵn sàng trên máy chủ (chờ triển khai route backend). Vui lòng nhờ Quản lý có quyền ORDER_RECEIPT hỗ trợ in phiếu.'
            );
          } else if (err?.status === 409) {
            const rawMsg = err?.error?.message || err?.message || '';
            if (rawMsg.includes('OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER')) {
              this.error.set('Yêu cầu in phiếu riêng bị từ chối: Đơn hàng phải ở trạng thái Đã thanh toán tiền mặt (PAID + CASH).');
            } else if (rawMsg.includes('RECEIPT_SNAPSHOT_INCOMPLETE')) {
              this.error.set('Dữ liệu snapshot của phiếu bán hàng chưa hoàn chỉnh trên máy chủ (409 Conflict).');
            } else {
              this.error.set('Đơn hàng chưa đủ điều kiện in phiếu bán hàng (409 Conflict). Yêu cầu đơn PAID và phương thức CASH.');
            }
          } else if (err instanceof Error && err.message.startsWith('INVALID_RECEIPT')) {
            this.error.set('Dữ liệu phiếu hoặc phân bổ thanh toán không hợp lệ. Không thể in phiếu này.');
          } else if (err?.status === 400) {
            this.error.set('Mã đơn hàng không hợp lệ (400 Bad Request).');
          } else if (err?.status === 500 || err?.name === 'TimeoutError') {
            this.error.set('Không thể lấy phiếu từ máy chủ (500 hoặc Timeout). Bạn có thể thử lại an toàn.');
          } else {
            this.error.set('Không thể lấy phiếu từ máy chủ. Kiểm tra quyền truy cập hoặc kết nối mạng rồi thử lại.');
          }
        },
      });
  }

  closePreview(): void {
    this.previewOpen.set(false);
    this.requestToken++;
    this.request?.unsubscribe();
    this.loading.set(false);
    this.receipt.set(null);
    this.loadedScope.set(null);
    this.notice.set(null);
    this.error.set(null);
  }

  print() {
    const content = this.content();
    if (!content || !this.previewOpen() || !this.visibleReceipt()?.items.length || this.loading()) return;
    try {
      this.printer.print(content.nativeElement, this.width());
      this.notice.set('Đã yêu cầu mở hộp thoại in. Hệ thống không xác nhận giấy đã được in.');
    } catch {
      this.error.set('Trình duyệt không mở được hộp thoại in. Bạn có thể thử lại.');
    }
  }

  paymentLabel(method: string): string {
    if (method === 'CASH') return 'Đã thu lúc bán · Tiền mặt';
    if (method === 'MANUAL_TRANSFER') return 'Đã thu lúc bán · Chuyển khoản thủ công';
    return 'Ghi nợ lúc bán';
  }

  formatMoney(value: string, currency?: string | null): string {
    const amount = formatReceiptDecimal(value);
    return currency ? `${amount} ${currency === 'VND' ? '₫' : currency}` : amount;
  }

  formatQuantity(value: string, unit: string | null): string {
    const quantity = formatReceiptDecimal(value);
    const label = receiptUnitLabel(unit);
    return label ? `${quantity} ${label}` : quantity;
  }

  hasValue(value: string | null | undefined): boolean {
    return !!value && /[1-9]/.test(value);
  }

  visibleWarnings(receipt: OrderReceipt): readonly string[] {
    // Giữ provenance trên DTO; không trộn ghi chú kỹ thuật vào mặt phiếu.
    return receipt.warnings.filter(warning => warning.trim() !== CURRENT_STORE_PRESENTATION_NOTE);
  }

  /**
   * Định dạng ngày giờ bán hàng (soldAt) chuẩn xác:
   * - Nếu là Java LocalDateTime không có timezone (ví dụ: '2026-11-18T09:00:00'):
   *   Tách trực tiếp ngày/tháng/năm giờ:phút, không thêm Z, không diễn giải thành UTC.
   * - Nếu có múi giờ (chứa 'Z' hoặc '+/-HH:mm'): chuyển đổi an toàn bằng Date.
   */
  formatSoldAt(value: string | null | undefined): string {
    if (!value) return '';
    const localMatch = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?/.exec(value);
    if (localMatch && !value.endsWith('Z') && !/[+-]\d{2}(?::?\d{2})?$/.test(value)) {
      const [, year, month, day, hours, minutes] = localMatch;
      return `${day}/${month}/${year} ${hours}:${minutes}`;
    }
    const parsed = new Date(value);
    if (isNaN(parsed.getTime())) return value;
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${pad(parsed.getDate())}/${pad(parsed.getMonth() + 1)}/${parsed.getFullYear()} ${pad(parsed.getHours())}:${pad(parsed.getMinutes())}`;
  }
}
