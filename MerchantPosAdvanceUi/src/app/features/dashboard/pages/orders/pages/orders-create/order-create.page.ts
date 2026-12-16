import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  HostListener,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { SkeletonModule } from 'primeng/skeleton';
import { PaginatorModule, PaginatorState } from 'primeng/paginator';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { PosService } from '../../../../../../core/services/orders/pos.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { OrderReceiptComponent } from '../../components/order-receipt/order-receipt.component';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import {
  badgeClasses,
  decomposeOrderLifecycle,
} from '../../../../../../shared/utils/order-status-presentation';

export type ConfirmCapabilityStatus =
  | 'ALLOWED_STORE_WIDE'
  | 'ALLOWED_OWN_ORDER'
  | 'DENIED_OTHER_STAFF'
  | 'DENIED_NO_CREATOR_DATA'
  | 'DENIED_NO_OWN_CAPABILITY'
  | 'DENIED_NO_PERMISSION';

export interface ParkedOrder {
  id: string;
  orderCode: string;
  totalAmount: number;
  storeId: string;
  createdAt: string;
  status: string;
  createdByUserId?: string;
  creatorName?: string;
}

const PARKED_ORDERS_STORAGE_PREFIX = 'posadvance_parked_orders';

@Component({
  selector: 'app-order-create',
  standalone: true,
  imports: [
    HasPermissionDirective,
    CommonModule,
    RouterModule,
    FormsModule,
    SkeletonModule,
    PaginatorModule,
    AppModalComponent,
    OrderReceiptComponent,
  ],
  templateUrl: './order-create.page.html',
  styleUrls: ['./order-create.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col flex-1 min-h-0 w-full h-full' },
})
export class OrderCreatePage {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() {
    return PERMISSIONS;
  }
  get actions() {
    return ACTION_POLICIES;
  }
  readonly storeContext = inject(StoreContextService);
  readonly pos = inject(PosService);
  private readonly orders = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);
  readonly products = signal<StoreProductManagementItem[]>([]);
  readonly cartItems = signal<{ product: StoreProductManagementItem; quantity: number; sellingUnitCode?: string }[]>([]);
  readonly isLoading = signal(false);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly actionError = signal<string | null>(null);
  readonly keyword = signal('');
  readonly page = signal(0);
  readonly total = signal(0);
  private readonly refresh = signal(0);

  /** Quản lý chuyển bước trên giao diện Mobile và Tablet (< xl): Sản phẩm -> Giỏ hàng -> Thanh toán */
  readonly activeMobileTab = signal<'CATALOG' | 'CART' | 'PAYMENT'>('CATALOG');
  readonly searchInputRef = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private lastStoreId: string | null = this.storeContext.currentStoreId();

  /** Phân rã trạng thái độc lập: Order, Payment, Fulfillment, Return. */
  readonly lifecycle = computed(() => decomposeOrderLifecycle(this.order()));
  readonly badgeClass = badgeClasses;

  /** Quản lý danh sách đơn chờ thanh toán tạm giữ (Parked Orders) */
  readonly parkedOrders = signal<ParkedOrder[]>([]);
  readonly isParkedModalOpen = signal(false);
  readonly isReceiptModalOpen = signal(false);

  readonly order = computed(() => this.pos.attempt()?.order);
  readonly locked = computed(() => this.submitting() || !!this.pos.attempt());
  readonly canCancel = computed(() => this.authorization.can(this.permissions.ORDER.CANCELLATION));
  readonly canRead = computed(() => this.authorization.can(this.permissions.ORDER.DIRECTORY));

  /**
   * Đánh giá quyền xác nhận thanh toán trực tiếp tại quầy theo Owner Decision (Wave 0.8):
   * - Quản lý / Chủ cửa hàng có quyền store-wide: ALLOWED_STORE_WIDE
   * - Thu ngân bắt buộc có capability ORDER_PAYMENT_CONFIRM_OWN từ Authorization API
   * - Creator từ backend trùng actor: ALLOWED_OWN_ORDER
   * - Tuyệt đối không dùng ORDER_CREATE hoặc role label làm bằng chứng quyền
   * - Nếu chưa có OWN capability: DENIED_NO_OWN_CAPABILITY (chờ cấp quyền)
   * - Nếu backend chưa trả thông tin creator: DENIED_NO_CREATOR_DATA
   * - Đơn của nhân viên khác: DENIED_OTHER_STAFF
   * - Phương thức thanh toán bắt buộc là CASH
   */
  readonly confirmStatus = computed<{
    canConfirm: boolean;
    status: ConfirmCapabilityStatus;
    reason: string;
  }>(() => {
    const ord = this.order();
    if (!ord || ord.status !== 'AWAITING_PAYMENT' || !this.sameStore()) {
      return {
        canConfirm: false,
        status: 'DENIED_NO_PERMISSION',
        reason: 'Đơn không ở trạng thái chờ thanh toán hoặc đang thao tác ở chi nhánh khác.',
      };
    }

    // 0. Phuong thuc thanh toan bat buoc phai la tien mat (CASH); khong tu suy doan neu thieu hoac undefined
    if (ord.paymentMethod !== 'CASH') {
      return {
        canConfirm: false,
        status: 'DENIED_NO_PERMISSION',
        reason:
          'Tính năng xác nhận tại quầy chỉ áp dụng cho đơn có phương thức thanh toán là tiền mặt (CASH).',
      };
    }

    // 1. Kiểm tra quyền xác nhận toàn chi nhánh (Store-wide: Quản lý hoặc Chủ cửa hàng)
    if (this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM)) {
      return {
        canConfirm: true,
        status: 'ALLOWED_STORE_WIDE',
        reason: 'Tài khoản có quyền Quản lý chi nhánh (ORDER_PAYMENT_CONFIRM toàn Store).',
      };
    }

    // 2. Thu ngân: Bắt buộc có capability ORDER_PAYMENT_CONFIRM_OWN
    const hasOwnCapability = this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN);
    if (!hasOwnCapability) {
      return {
        canConfirm: false,
        status: 'DENIED_NO_OWN_CAPABILITY',
        reason:
          'Tài khoản thu ngân chưa được cấp quyền xác nhận tiền mặt (yêu cầu quyền ORDER_PAYMENT_CONFIRM_OWN). Đang chờ Quản lý cấp quyền hoặc duyệt thanh toán.',
      };
    }

    // 3. Thu ngân: Đối chiếu định danh Keycloak subject tin cậy từ dữ liệu backend (cashierKeycloakUserId)
    const creatorUserId = ord.cashierKeycloakUserId;
    const currentSubjectId = this.authorization.subjectId();

    if (!creatorUserId) {
      // Backend chưa cung cấp định danh người tạo: TUYỆT ĐỐI không dùng ORDER_CREATE để tự suy đoán
      return {
        canConfirm: false,
        status: 'DENIED_NO_CREATOR_DATA',
        reason:
          'Máy chủ chưa cung cấp mã người tạo đơn để xác minh Own-Order. Yêu cầu Quản lý duyệt thanh toán.',
      };
    }

    // 4. Đối chiếu creator với actor hiện tại (Keycloak subject)
    const isCreator = !!currentSubjectId && creatorUserId === currentSubjectId;

    if (isCreator) {
      return {
        canConfirm: true,
        status: 'ALLOWED_OWN_ORDER',
        reason: 'Đơn hàng do chính bạn tạo tại quầy, đủ điều kiện tự xác nhận thu tiền mặt.',
      };
    }

    // 5. Đơn của nhân viên khác
    return {
      canConfirm: false,
      status: 'DENIED_OTHER_STAFF',
      reason: 'Đơn hàng được tạo bởi nhân viên khác. Bạn không thể xác nhận đơn của người khác.',
    };
  });

  readonly canConfirm = computed(() => this.confirmStatus().canConfirm);

  readonly canFinish = computed(() =>
    ['PAID', 'FULFILLED', 'COMPLETED', 'CANCELLED', 'FAILED', 'EXPIRED'].includes(
      this.order()?.status ?? '',
    ),
  );

  readonly isOwnOrder = computed(() => {
    const ord = this.order();
    const currentSubjectId = this.authorization.subjectId();
    return (
      !!ord?.cashierKeycloakUserId &&
      !!currentSubjectId &&
      ord.cashierKeycloakUserId === currentSubjectId
    );
  });

  readonly canPrintReceipt = computed(() => {
    const ord = this.order();
    if (!ord) return false;
    // 1. Quản lý có ORDER_RECEIPT: cho phép in phiếu theo chính sách quản lý (PAID, FULFILLED, COMPLETED)
    if (this.authorization.can(this.permissions.ORDER.RECEIPT)) {
      return ['PAID', 'FULFILLED', 'COMPLETED'].includes(ord.status);
    }
    // 2. Thu ngân (chỉ có capability ORDER_PAYMENT_CONFIRM_OWN): Backend OWN receipt hiện chỉ chấp nhận Order PAID + CASH
    return (
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) &&
      this.isOwnOrder() &&
      ord.status === 'PAID' &&
      ord.paymentMethod === 'CASH'
    );
  });

  readonly receiptNoticeMessage = computed(() => {
    const ord = this.order();
    if (!ord) return null;
    const hasReceiptRead = this.authorization.can(this.permissions.ORDER.RECEIPT);
    const hasOwn =
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) && this.isOwnOrder();

    if (!hasReceiptRead && hasOwn && (ord.status === 'FULFILLED' || ord.status === 'COMPLETED')) {
      return `Đơn hàng ở trạng thái ${ord.status}. Tính năng in lại phiếu cho đơn FULFILLED/COMPLETED qua API Thu ngân đang chờ phê duyệt mở rộng từ Chủ sở hữu (Owner).`;
    }
    return null;
  });
  readonly sameStore = computed(
    () =>
      !this.pos.attempt() ||
      this.pos.attempt()?.payload.storeId === this.storeContext.currentStoreId(),
  );
  readonly cartTotal = computed(() =>
    this.cartItems().reduce((sum, i) => sum + i.quantity * this.lineUnitPrice(i), 0),
  );
  readonly totalCartCount = computed(() =>
    this.cartItems().reduce((sum, item) => sum + item.quantity, 0),
  );
  readonly validTotal = computed(
    () => Number.isSafeInteger(this.cartTotal()) && this.cartTotal() > 0,
  );

  /** Danh sách đơn vị bán hợp lệ đã cấu hình giá (không tự nhân giá cơ sở trên UI). */
  pricedSellingUnits(product: StoreProductManagementItem) {
    return (product.sellingUnits ?? []).filter(
      (u) => u.priceConfigured && typeof u.effectivePrice === 'number' && u.effectivePrice > 0,
    );
  }

  cartItemUnitOption(item: { product: StoreProductManagementItem; sellingUnitCode?: string }) {
    const code = item.sellingUnitCode || item.product.unitCode;
    return this.pricedSellingUnits(item.product).find((u) => u.unitCode === code) ?? null;
  }

  lineUnitPrice(item: { product: StoreProductManagementItem; sellingUnitCode?: string }): number {
    return this.cartItemUnitOption(item)?.effectivePrice ?? item.product.effectiveDisplayPrice!;
  }

  selectCartUnit(productId: string, unitCode: string): void {
    if (this.locked()) return;
    this.cartItems.update((items) =>
      items.map((i) => (i.product.productId === productId ? { ...i, sellingUnitCode: unitCode } : i)),
    );
  }

  isCartQtyValid(item: { product: StoreProductManagementItem; quantity: number; sellingUnitCode?: string }): boolean {
    if (!Number.isFinite(item.quantity) || item.quantity <= 0) return false;
    const opt = this.cartItemUnitOption(item);
    if (!opt || !opt.allowFractional) {
      return Number.isSafeInteger(item.quantity);
    }
    const parts = String(item.quantity).split('.');
    return (parts[1]?.length ?? 0) <= opt.decimalPrecision;
  }
  private readonly query = computed(() => ({
    storeId: this.storeContext.currentStoreId(),
    keyword: this.keyword(),
    page: this.page(),
    refresh: this.refresh(),
  }));

  constructor() {
    this.restoreParkedOrders();

    effect(() => {
      // Khi thay đổi store, domain, membership hoặc subject: xóa ngay giỏ hàng của Store cũ và nạp lại đơn tạm giữ đúng ngữ cảnh.
      this.authorization.subjectId();
      this.authorization.membershipDomain();
      this.authorization.membershipId();
      this.authorization.merchantId();
      const storeId = this.storeContext.currentStoreId();
      untracked(() => {
        if (storeId !== this.lastStoreId) {
          this.lastStoreId = storeId;
          this.cartItems.set([]);
          this.page.set(0);
          if (!this.pos.attempt()) {
            this.activeMobileTab.set('CATALOG');
          }
        }
        this.closeReceiptModal();
        this.closeParkedModal();
        this.actionError.set(null);
        this.restoreParkedOrders();
      });
    });

    effect(() => {
      // Khi có đơn hoặc phiên checkout đang xử lý trên quầy, tự động đưa Mobile sang bước Thanh toán.
      const hasAttempt = !!this.pos.attempt();
      untracked(() => {
        if (hasAttempt) {
          this.activeMobileTab.set('PAYMENT');
        } else if (this.activeMobileTab() === 'PAYMENT') {
          this.activeMobileTab.set('CATALOG');
        }
      });
    });

    effect(() => {
      this.products();
      this.cartItems.update((items) =>
        items.filter((item) =>
          this.products().some(
            (p) =>
              p.productId === item.product.productId &&
              p.storeId === this.storeContext.currentStoreId(),
          ),
        ),
      );
    });

    toObservable(this.query)
      .pipe(
        switchMap((q) => {
          if (!q.storeId) return of({ content: [], totalElements: 0 });
          this.isLoading.set(true);
          this.errorMessage.set(null);
          return this.pos.getProducts(q.storeId, q.keyword, q.page).pipe(
            catchError((err) => {
              this.errorMessage.set(
                err?.message === 'INVALID_SELLING_PRICE_OR_STORE'
                  ? 'Một số sản phẩm chưa sẵn sàng bán tại cửa hàng đã chọn. Vui lòng đối chiếu với quản lý.'
                  : 'Không thể tải danh sách sản phẩm. Thử tải lại cửa hàng hoặc làm mới trang.',
              );
              return of({ content: [], totalElements: 0 });
            }),
            finalize(() => this.isLoading.set(false)),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((res) => {
        this.products.set(res.content);
        this.total.set(res.totalElements);
      });
  }

  private getStorageKey(): string | null {
    const subjectId = this.authorization.subjectId();
    const merchantId = this.authorization.merchantId();
    const domain = this.authorization.membershipDomain();
    const membershipId = this.authorization.membershipId();
    const storeId = this.storeContext.currentStoreId();
    if (!subjectId || !storeId) return null;
    return `${PARKED_ORDERS_STORAGE_PREFIX}_${merchantId || 'm'}_${domain || 'd'}_${membershipId || 'mem'}_${storeId}_${subjectId}`;
  }

  private restoreParkedOrders() {
    const key = this.getStorageKey();
    if (!key) {
      this.parkedOrders.set([]);
      return;
    }
    try {
      const raw = sessionStorage.getItem(key);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (Array.isArray(parsed)) {
          const currentStoreId = this.storeContext.currentStoreId();
          const valid = parsed.filter(
            (o) => o && typeof o.id === 'string' && o.storeId === currentStoreId,
          );
          this.parkedOrders.set(valid);
          return;
        }
      }
    } catch {}
    this.parkedOrders.set([]);
  }

  private saveParkedOrders() {
    const key = this.getStorageKey();
    if (!key) return;
    try {
      const safeData = this.parkedOrders().map((o) => ({
        id: o.id,
        orderCode: o.orderCode,
        totalAmount: o.totalAmount,
        storeId: o.storeId,
        createdAt: o.createdAt,
        status: o.status,
        createdByUserId: o.createdByUserId,
        creatorName: o.creatorName,
      }));
      sessionStorage.setItem(key, JSON.stringify(safeData));
    } catch {}
  }

  @HostListener('window:keydown', ['$event'])
  onPosShortcut(event: KeyboardEvent): void {
    const tag = (event.target as HTMLElement | null)?.tagName ?? '';
    if (event.key === '/' && !event.ctrlKey && !event.metaKey && !['INPUT', 'TEXTAREA', 'SELECT'].includes(tag)) {
      event.preventDefault();
      this.searchInputRef()?.nativeElement?.focus();
    }
  }

  setMobileTab(tab: 'CATALOG' | 'CART' | 'PAYMENT') {
    this.activeMobileTab.set(tab);
  }

  onPageChange(e: PaginatorState) {
    this.page.set(e.page ?? 0);
  }
  paginate(e: PaginatorState) {
    this.onPageChange(e);
  }
  onSearch(term: string) {
    this.keyword.set(term);
    this.page.set(0);
  }
  search(term: string) {
    this.onSearch(term);
  }
  clearSearch(input?: HTMLInputElement) {
    if (input) input.value = '';
    this.onSearch('');
  }
  getCartQuantity(productId: string): number {
    return this.cartItems().find((i) => i.product.productId === productId)?.quantity || 0;
  }
  changeQty(id: string, delta: number) {
    this.updateQuantity(id, delta);
  }
  clearCart() {
    if (!this.locked()) {
      this.cartItems.set([]);
    }
  }
  selectCheckoutStore(event: Event) {
    const storeId = (event.target as HTMLSelectElement).value;
    if (storeId) {
      this.storeContext.setCurrentStore(storeId);
      this.retry();
    }
  }
  retry() {
    this.refresh.update((v) => v + 1);
  }
  addToCart(product: StoreProductManagementItem) {
    if (this.locked()) return;
    if (!product.productKind) {
      this.actionError.set('Cần phân loại sản phẩm trước khi bán.');
      return;
    }
    this.actionError.set(null);
    this.cartItems.update((items) => {
      const existing = items.find((i) => i.product.productId === product.productId);
      if (existing) {
        return items.map((i) =>
          i.product.productId === product.productId ? { ...i, quantity: i.quantity + 1 } : i,
        );
      }
      return [...items, { product, quantity: 1 }];
    });
  }
  updateQuantity(id: string, delta: number) {
    if (this.locked()) return;
    this.cartItems.update((items) =>
      items
        .map((i) => (i.product.productId === id ? { ...i, quantity: i.quantity + delta } : i))
        .filter((i) => i.quantity > 0),
    );
  }
  remove(id: string) {
    if (!this.locked())
      this.cartItems.update((items) => items.filter((i) => i.product.productId !== id));
  }
  onCheckout() {
    if (
      !this.authorization.canAccess({
        allOf: [
          this.permissions.ORDER.POS_OPERATION,
          this.permissions.PRICING.CATALOG,
        ],
      })
    )
      return;
    const storeId = this.storeContext.currentStoreId();
    if (this.submitting() || !storeId || !this.sameStore()) return;
    if (this.order()) return;
    if (
      !this.pos.attempt() &&
      (!this.cartItems().length ||
        !this.validTotal() ||
        this.cartItems().some(
          (i) => !this.isCartQtyValid(i) || i.product.storeId !== storeId,
        ))
    )
      return;
    this.submitting.set(true);
    this.actionError.set(null);
    this.pos
      .checkout({
        storeId,
        paymentMethod: 'CASH',
        items: this.cartItems().map((i) => ({
          variantId: i.product.productId,
          quantity: i.quantity,
          ...(i.sellingUnitCode ? { sellingUnitCode: i.sellingUnitCode } : {}),
        })),
      })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.activeMobileTab.set('PAYMENT');
        },
        error: () => {
          this.activeMobileTab.set('PAYMENT');
          this.actionError.set(
            'Chưa xác định được kết quả tạo đơn. Thử lại sẽ gửi đúng nội dung và khóa ban đầu. Không tạo giao dịch mới.',
          );
        },
      });
  }

  refreshOrder() {
    if (!this.sameStore()) return;
    const order = this.order();
    if (!order || this.submitting()) return;
    this.submitting.set(true);
    this.actionError.set(null);

    const hasOrderRead = this.authorization.can(this.permissions.ORDER.DIRECTORY);
    const hasOwnConfirm = this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN);
    const isOwn = this.isOwnOrder();

    if (hasOrderRead) {
      this.orders
        .getOrder(order.id)
        .pipe(
          finalize(() => this.submitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (result) => {
            this.pos.recordOrder(result);
            this.parkedOrders.update((list) =>
              list.map((o) => (o.id === result.id ? { ...o, status: result.status } : o)),
            );
            if (
              result.status === 'PAID' ||
              result.status === 'COMPLETED' ||
              result.status === 'FULFILLED'
            ) {
              this.removeParkedOrder(result.id);
            }
            this.saveParkedOrders();
          },
          error: (err) => {
            if (err?.status === 403) {
              this.actionError.set(
                'Tài khoản không có quyền ORDER_DIRECTORY để tra cứu đơn từ xa. Đang giữ thông tin đối soát tại quầy.',
              );
            } else {
              this.actionError.set(
                'Không thể kiểm tra trạng thái đơn từ máy chủ. Vui lòng thử lại.',
              );
            }
          },
        });
    } else if (hasOwnConfirm && isOwn) {
      // Cashier path: sử dụng GET /api/v1/orders/{id}/own-payment-status
      this.orders
        .getOwnPaymentStatus(order.id)
        .pipe(
          finalize(() => this.submitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (statusRes) => {
            const updatedOrder: OrderResponse = {
              ...order,
              status: statusRes.orderStatus,
              totalAmount: Number(statusRes.totalAmount) || order.totalAmount,
              totalAmountString: statusRes.totalAmount,
              currencyCode: statusRes.currencyCode,
              paymentMethod: statusRes.paymentMethod || order.paymentMethod,
            };
            this.pos.recordOrder(updatedOrder);
            this.parkedOrders.update((list) =>
              list.map((o) =>
                o.id === statusRes.orderId ? { ...o, status: statusRes.orderStatus } : o,
              ),
            );
            if (
              statusRes.orderStatus === 'PAID' ||
              statusRes.orderStatus === 'COMPLETED' ||
              statusRes.orderStatus === 'FULFILLED'
            ) {
              this.removeParkedOrder(statusRes.orderId);
            }
            this.saveParkedOrders();
          },
          error: (err) => {
            if (err?.status === 401) {
              this.actionError.set(
                'Phiên làm việc đã hết hạn hoặc không hợp lệ (401 Unauthorized). Vui lòng đăng nhập lại.',
              );
            } else if (err?.status === 403) {
              this.actionError.set(
                'Từ chối truy cập (403 Forbidden): Không có quyền đọc trạng thái đơn hàng này.',
              );
            } else if (err?.status === 404) {
              this.actionError.set(
                'Tính năng tra cứu trạng thái riêng (own-payment-status) chưa sẵn sàng trên máy chủ (chờ triển khai route backend). Vui lòng liên hệ Quản lý kiểm tra đơn hàng.',
              );
            } else if (err?.status === 409) {
              this.actionError.set(
                'Dữ liệu trạng thái đơn hàng chưa hoàn tất trên máy chủ (409 Conflict). Vui lòng thử lại.',
              );
            } else if (err?.status === 500 || err?.name === 'TimeoutError') {
              this.actionError.set(
                'Yêu cầu kiểm tra trạng thái bị quá thời gian chờ (Timeout) hoặc máy chủ lỗi (500). Trạng thái đơn chưa xác định. Vui lòng bấm "Kiểm tra trạng thái" lại.',
              );
            } else {
              this.actionError.set(
                'Không thể kiểm tra trạng thái đơn từ máy chủ. Vui lòng thử lại.',
              );
            }
          },
        });
    } else {
      this.submitting.set(false);
      this.actionError.set(
        'Tài khoản không có quyền ORDER_DIRECTORY hoặc quyền xác nhận đơn của tôi để kiểm tra trạng thái.',
      );
    }
  }

  inspectCheckout() {
    if (!this.authorization.can(this.permissions.ORDER.POS_OPERATION)) return;
    if (this.submitting() || !this.sameStore()) return;
    this.submitting.set(true);
    this.actionError.set(null);
    this.pos
      .inspectCheckout()
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          if (result.orderId) {
            this.orders
              .getOrder(result.orderId)
              .pipe(takeUntilDestroyed(this.destroyRef))
              .subscribe({
                next: (order) => this.pos.recordOrder(order),
                error: () =>
                  this.actionError.set('Đã có Order. Không tạo đơn mới; thử tải lại trạng thái.'),
              });
          }
        },
        error: () =>
          this.actionError.set(
            'Không thể đối chiếu checkout. Giữ nguyên yêu cầu để thử lại an toàn.',
          ),
      });
  }

  discardFailed() {
    this.pos.discardFailed();
    this.cartItems.set([]);
    this.actionError.set(null);
  }

  confirmDirectPayment() {
    if (!this.confirmStatus().canConfirm) return;
    const order = this.order();
    if (!order || order.status !== 'AWAITING_PAYMENT' || !this.sameStore() || this.submitting())
      return;
    this.submitting.set(true);
    this.actionError.set(null);
    this.orders
      .confirmDirectPayment(order.id, 'CASH')
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          // Tuyệt đối không báo PAID trước khi backend trả kết quả thành công hợp lệ
          if (
            result &&
            (result.status === 'PAID' ||
              result.status === 'COMPLETED' ||
              result.status === 'FULFILLED')
          ) {
            this.pos.recordOrder(result);
            this.removeParkedOrder(result.id);
          } else {
            this.actionError.set(
              'Máy chủ phản hồi trạng thái chưa hoàn tất: ' + (result?.status || 'UNKNOWN'),
            );
          }
        },
        error: (err) => {
          if (err?.status === 401) {
            this.actionError.set(
              'Phiên làm việc đã hết hạn (401 Unauthorized). Vui lòng đăng nhập lại.',
            );
          } else if (err?.status === 403) {
            this.actionError.set(
              'Từ chối truy cập (403 Forbidden): Bạn không có quyền xác nhận đơn hàng này.',
            );
          } else if (err?.status === 404) {
            this.actionError.set('Không tìm thấy đơn hàng trên hệ thống (404 Not Found).');
          } else if (err?.status === 409) {
            this.actionError.set(
              'Xung đột trạng thái (409 Conflict): Đơn có thể đã được duyệt hoặc hủy trước đó.',
            );
          } else if (
            err?.name === 'TimeoutError' ||
            err?.status === 0 ||
            err?.status === 504 ||
            err?.status === 500
          ) {
            this.actionError.set(
              'Yêu cầu xác nhận bị quá thời gian chờ (Timeout) hoặc máy chủ bận. Trạng thái kết quả chưa xác định (UNKNOWN). Không tự động thử lại thanh toán. Vui lòng nhấn "Kiểm tra trạng thái" trước khi thao tác tiếp.',
            );
          } else {
            this.actionError.set(
              err?.error?.message ||
                err?.error ||
                'Chưa xác nhận được thanh toán. Kiểm tra lại trạng thái đơn trước khi thử xác nhận tiếp.',
            );
          }
        },
      });
  }

  cancelCurrentOrder() {
    if (!this.canCancel()) return;
    const order = this.order();
    if (!order || order.status !== 'AWAITING_PAYMENT' || !this.sameStore() || this.submitting())
      return;
    this.submitting.set(true);
    this.actionError.set(null);
    this.orders
      .cancelOrder(order.id, 'Hủy giao dịch tiền mặt tại quầy')
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          this.pos.recordOrder(result);
          this.removeParkedOrder(result.id);
        },
        error: (err) => {
          if (err?.status === 403) {
            this.actionError.set('Bạn không có quyền ORDER_CANCELLATION để hủy đơn hàng.');
          } else if (err?.status === 409) {
            this.actionError.set(
              'Đơn hàng đã được thanh toán hoặc đã hủy trước đó (409 Conflict).',
            );
          } else {
            this.actionError.set(
              'Không thể hủy đơn hàng lúc này. Vui lòng thử lại hoặc kiểm tra trạng thái.',
            );
          }
        },
      });
  }

  /**
   * Lưu tạm đơn hàng đang AWAITING_PAYMENT vào danh sách chờ và dọn quầy để phục vụ khách tiếp theo.
   * Đơn không bị mất, không bị đánh dấu PAID hay CANCELLED.
   */
  parkCurrentOrderAndContinue() {
    const current = this.order();
    if (current) {
      const persona = this.authorization.personaLabel();
      const parked: ParkedOrder = {
        id: current.id,
        orderCode: current.orderCode,
        totalAmount: current.totalAmount,
        storeId: current.storeId || this.storeContext.currentStoreId() || '',
        createdAt: current.createdAt || new Date().toISOString(),
        status: current.status,
        createdByUserId: current.cashierKeycloakUserId || undefined,
        creatorName: persona || 'Thu ngân',
      };

      this.parkedOrders.update((list) => [
        parked,
        ...list.filter((o) => o.id !== parked.id && o.orderCode !== parked.orderCode),
      ]);
      this.saveParkedOrders();
    }

    this.pos.park();
    this.cartItems.set([]);
    this.actionError.set(null);
    this.retry();
  }

  newSale() {
    if (this.order()?.status === 'AWAITING_PAYMENT') {
      this.parkCurrentOrderAndContinue();
      return;
    }
    if (!this.canFinish()) return;
    this.pos.finish();
    this.cartItems.set([]);
    this.actionError.set(null);
    this.retry();
  }

  // --- Quản lý Modal In phiếu bán hàng tại quầy ---
  openReceiptModal() {
    this.isReceiptModalOpen.set(true);
  }

  closeReceiptModal() {
    this.isReceiptModalOpen.set(false);
  }

  // --- Quản lý danh sách Parked Orders ---
  toggleParkedModal() {
    this.isParkedModalOpen.update((v) => !v);
  }

  closeParkedModal() {
    this.isParkedModalOpen.set(false);
  }

  isOwnParkedOrder(order: ParkedOrder): boolean {
    const currentSubjectId = this.authorization.subjectId();
    return !!order.createdByUserId && !!currentSubjectId && order.createdByUserId === currentSubjectId;
  }

  resumeParkedOrder(parked: ParkedOrder) {
    if (this.order()) {
      this.actionError.set(
        'Đang có đơn hàng trên quầy. Vui lòng hoàn tất hoặc lưu tạm đơn hiện tại trước khi mở đơn khác.',
      );
      this.closeParkedModal();
      return;
    }

    if (parked.status && parked.status !== 'AWAITING_PAYMENT') {
      this.actionError.set(
        `Không thể mở lại đơn hàng ở trạng thái ${parked.status}. Chỉ có thể mở lại đơn đang chờ thanh toán (AWAITING_PAYMENT).`,
      );
      this.closeParkedModal();
      return;
    }

    this.submitting.set(true);
    const hasOrderRead = this.authorization.can(this.permissions.ORDER.DIRECTORY);
    const hasOwnConfirm = this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN);
    const isOwn = this.isOwnParkedOrder(parked);

    if (hasOrderRead) {
      this.orders
        .getOrder(parked.id)
        .pipe(
          finalize(() => this.submitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (order) => {
            if (order.status !== 'AWAITING_PAYMENT') {
              this.actionError.set(
                `Đơn hàng ${order.orderCode} hiện ở trạng thái ${order.status} trên máy chủ (không còn chờ thanh toán). Đã cập nhật trạng thái mới nhất.`,
              );
              this.parkedOrders.update((list) =>
                list.map((o) => (o.id === order.id ? { ...o, status: order.status } : o)),
              );
              this.saveParkedOrders();
              this.closeParkedModal();
              return;
            }
            this.pos.resume(order, parked.storeId);
            this.closeParkedModal();
          },
          error: (err) => {
            if (err?.status === 404) {
              this.actionError.set('Đơn hàng không tồn tại trên hệ thống máy chủ.');
            } else if (err?.status === 403) {
              this.actionError.set(
                'Bạn không có quyền truy cập thông tin đơn hàng này từ máy chủ.',
              );
            } else {
              this.actionError.set(
                'Không thể nạp lại thông tin đơn hàng từ máy chủ. Vui lòng thử lại.',
              );
            }
          },
        });
    } else if (hasOwnConfirm && isOwn) {
      // Cashier path: đối soát và nạp lại đơn chờ bằng getOwnPaymentStatus
      this.orders
        .getOwnPaymentStatus(parked.id)
        .pipe(
          finalize(() => this.submitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (statusRes) => {
            if (statusRes.orderStatus !== 'AWAITING_PAYMENT') {
              this.actionError.set(
                `Đơn hàng ${parked.orderCode} hiện ở trạng thái ${statusRes.orderStatus} trên máy chủ (không còn chờ thanh toán). Đã cập nhật trạng thái mới nhất.`,
              );
              this.parkedOrders.update((list) =>
                list.map((o) =>
                  o.id === statusRes.orderId ? { ...o, status: statusRes.orderStatus } : o,
                ),
              );
              if (
                statusRes.orderStatus === 'PAID' ||
                statusRes.orderStatus === 'COMPLETED' ||
                statusRes.orderStatus === 'FULFILLED'
              ) {
                this.removeParkedOrder(statusRes.orderId);
              }
              this.saveParkedOrders();
              this.closeParkedModal();
              return;
            }
            const resumedOrder: OrderResponse = {
              id: parked.id,
              orderCode: parked.orderCode,
              totalAmount: Number(statusRes.totalAmount) || parked.totalAmount,
              totalAmountString: statusRes.totalAmount,
              currencyCode: statusRes.currencyCode,
              status: statusRes.orderStatus,
              storeId: parked.storeId,
              createdAt: parked.createdAt,
              paymentMethod: statusRes.paymentMethod || 'CASH',
              cashierKeycloakUserId: statusRes.cashierKeycloakUserId || parked.createdByUserId,
            };
            this.pos.resume(resumedOrder, parked.storeId);
            this.closeParkedModal();
          },
          error: (err) => {
            if (err?.status === 401) {
              this.actionError.set(
                'Phiên làm việc đã hết hạn hoặc không hợp lệ (401 Unauthorized). Vui lòng đăng nhập lại.',
              );
            } else if (err?.status === 403) {
              this.actionError.set(
                'Từ chối truy cập (403 Forbidden): Bạn không có quyền truy cập trạng thái đơn hàng này.',
              );
            } else if (err?.status === 404) {
              this.actionError.set(
                'Tính năng đối soát trạng thái riêng chưa sẵn sàng trên máy chủ (chờ triển khai route backend). Vui lòng liên hệ Quản lý.',
              );
            } else {
              this.actionError.set(
                'Không thể nạp lại trạng thái đơn hàng từ máy chủ. Vui lòng thử lại.',
              );
            }
          },
        });
    } else {
      this.submitting.set(false);
      this.actionError.set('Bạn không có quyền truy cập đơn hàng này.');
      this.closeParkedModal();
    }
  }

  checkParkedOrderStatus(parked: ParkedOrder) {
    if (this.authorization.can(this.permissions.ORDER.DIRECTORY)) {
      this.orders
        .getOrder(parked.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (fresh) => {
            this.parkedOrders.update((list) =>
              list.map((o) => (o.id === fresh.id ? { ...o, status: fresh.status } : o)),
            );
            if (
              fresh.status === 'PAID' ||
              fresh.status === 'COMPLETED' ||
              fresh.status === 'FULFILLED'
            ) {
              this.removeParkedOrder(fresh.id);
            }
            this.saveParkedOrders();
          },
        });
    } else if (
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) &&
      this.isOwnParkedOrder(parked)
    ) {
      this.orders
        .getOwnPaymentStatus(parked.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (fresh) => {
            this.parkedOrders.update((list) =>
              list.map((o) => (o.id === fresh.orderId ? { ...o, status: fresh.orderStatus } : o)),
            );
            if (
              fresh.orderStatus === 'PAID' ||
              fresh.orderStatus === 'COMPLETED' ||
              fresh.orderStatus === 'FULFILLED'
            ) {
              this.removeParkedOrder(fresh.orderId);
            }
            this.saveParkedOrders();
          },
        });
    }
  }

  removeParkedOrder(id: string) {
    this.parkedOrders.update((list) => list.filter((o) => o.id !== id));
    this.saveParkedOrders();
  }
}
