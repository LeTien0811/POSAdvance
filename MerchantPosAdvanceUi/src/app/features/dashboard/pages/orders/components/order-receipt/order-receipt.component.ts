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
import { SkeletonModule } from 'primeng/skeleton';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { OrderReceiptService } from '../../../../../../core/services/orders/order-receipt.service';
import { ReceiptPrintService } from '../../../../../../core/services/orders/receipt-print.service';
import { OrderReceipt } from '../../../../../../shared/interfaces/order-receipt.interface';

@Component({
  selector: 'app-order-receipt',
  standalone: true,
  imports: [CommonModule, SkeletonModule],
  templateUrl: './order-receipt.component.html',
  styleUrl: './order-receipt.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderReceiptComponent {
  readonly orderId = input.required<string>();
  readonly storeId = input.required<string>();
  readonly isOwnOrder = input<boolean>(false);
  readonly orderStatus = input<string | undefined>(undefined);
  readonly paymentMethod = input<string | undefined>(undefined);

  readonly receipt = signal<OrderReceipt | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly width = signal<58 | 80>(80);

  readonly permissions = PERMISSIONS;
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(OrderReceiptService);
  private readonly printer = inject(ReceiptPrintService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly content = viewChild<ElementRef<HTMLElement>>('receiptContent');
  private request?: Subscription;

  readonly canViewReceipt = computed(() => {
    if (!this.auth.ready()) return false;
    // 1. Quản lý có quyền xem biên lai toàn chi nhánh (ORDER_RECEIPT):
    if (this.auth.can(this.permissions.ORDER.RECEIPT)) return true;
    // 2. Thu ngân có capability ORDER_PAYMENT_CONFIRM_OWN và là đơn của mình:
    // Backend OWN receipt hiện chỉ cho phép Order PAID + CASH.
    const isCashierOwn = this.auth.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) && this.isOwnOrder();
    if (!isCashierOwn) return false;
    const st = this.orderStatus();
    const pm = this.paymentMethod();
    if (st && st !== 'PAID') return false;
    if (pm && pm !== 'CASH') return false;
    return true;
  });

  constructor() {
    effect(() => {
      this.orderId();
      this.storeId();
      this.isOwnOrder();
      this.orderStatus();
      this.paymentMethod();
      this.auth.ready();
      this.auth.context.currentStoreId();
      this.auth.can(PERMISSIONS.ORDER.RECEIPT);
      this.auth.can(PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      this.request?.unsubscribe();
      this.receipt.set(null);
      this.loading.set(false);
      this.error.set(null);
      this.notice.set(null);
    });
  }

  preview() {
    if (this.loading() || !this.auth.ready()) return;
    if (!this.canViewReceipt()) {
      const st = this.orderStatus();
      if (st && (st === 'FULFILLED' || st === 'COMPLETED')) {
        this.error.set(
          `Đơn hàng ở trạng thái ${st}. Tính năng in lại phiếu cho đơn FULFILLED/COMPLETED qua API Thu ngân đang chờ phê duyệt mở rộng từ Chủ sở hữu (Owner).`,
        );
        return;
      }
      this.error.set(
        'Từ chối truy cập: Tài khoản không có quyền xem hoặc in phiếu bán hàng (yêu cầu quyền ORDER_RECEIPT hoặc ORDER_PAYMENT_CONFIRM_OWN cho đơn PAID và CASH của chính mình).',
      );
      return;
    }
    const id = this.orderId();
    const store = this.storeId();
    if (this.auth.context.currentStoreId() && this.auth.context.currentStoreId() !== store) return;
    this.loading.set(true);
    this.error.set(null);
    this.receipt.set(null);
    this.notice.set(null);

    // Dual-path routing:
    // Nếu có quyền ORDER_RECEIPT: gọi endpoint quản lý /receipt
    // Nếu không có ORDER_RECEIPT nhưng có ORDER_PAYMENT_CONFIRM_OWN và là đơn của mình: gọi endpoint /own-receipt
    const useOwn = this.auth.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) && this.isOwnOrder()
      && this.orderStatus() === 'PAID' && this.paymentMethod() === 'CASH';
    const hasReceiptPermission = !useOwn && this.auth.can(this.permissions.ORDER.RECEIPT);
    const receipt$ = hasReceiptPermission ? this.api.get(id) : this.api.getOwnReceipt(id);

    this.request = receipt$
      .pipe(
        finalize(() => this.loading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          if (result.storeId !== store || result.orderId !== this.orderId()) {
            this.error.set('Phiếu không thuộc cửa hàng/đơn hàng đang chọn.');
            return;
          }
          this.receipt.set(result);
        },
        error: (err) => {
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

  print() {
    const content = this.content();
    if (!content || !this.receipt() || !this.auth.ready() || !this.canViewReceipt()) return;
    try {
      this.printer.print(content.nativeElement, this.width());
      this.notice.set('Đã yêu cầu mở hộp thoại in. Hệ thống không xác nhận giấy đã được in.');
    } catch {
      this.error.set('Trình duyệt không mở được hộp thoại in. Bạn có thể thử lại.');
    }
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
