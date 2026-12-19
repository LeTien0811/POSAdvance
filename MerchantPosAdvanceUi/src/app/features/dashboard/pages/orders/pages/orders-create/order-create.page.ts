import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES, POS_ACCESS_POLICY } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { SkeletonModule } from 'primeng/skeleton';
import { PaginatorModule, PaginatorState } from 'primeng/paginator';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap, timeout, filter, map, EMPTY } from 'rxjs';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { PosProduct, PosSellingUnit, PosService } from '../../../../../../core/services/orders/pos.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { OrderReceiptComponent } from '../../components/order-receipt/order-receipt.component';
import {
  OrderItemResponse, OrderResponse, PosPromotionDisplay,
  posPromotionDisplay,
} from '../../../../../../shared/interfaces/order.interface';
import { CustomersService, CustomerView } from '../../../../../../core/services/customers/customers.service';
import { PosCashAccount, MoneyService } from '../../../../../../core/services/finance/money.service';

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

interface PosCartItem { product: PosProduct; quantity: number; sellingUnitCode?: string; }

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
  readonly posAccessPolicy = POS_ACCESS_POLICY;
  readonly storeContext = inject(StoreContextService);
  readonly pos = inject(PosService);
  private readonly orders = inject(OrderService);
  private readonly customers = inject(CustomersService);
  private readonly money = inject(MoneyService);
  private readonly loadedCashAccounts = signal<PosCashAccount[]>([]);
  private readonly cashLoadedKey = signal('');
  private readonly cashRetry = signal(0);
  readonly cashLoading = signal(false);
  readonly cashError = signal<string | null>(null);
  readonly cashAccountId = signal('');
  private readonly destroyRef = inject(DestroyRef);
  readonly products = signal<PosProduct[]>([]);
  readonly cartItems = signal<PosCartItem[]>([]);
  readonly isLoading = signal(false);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly actionError = signal<string | null>(null);
  readonly keyword = signal('');
  /** FIN-07: phương thức thanh toán tại quầy; DEBT (ghi sổ nợ) bắt buộc chọn khách. */
  readonly paymentMethod = signal<'CASH' | 'DEBT'>('CASH');
  readonly debtCustomer = signal<CustomerView | null>(null);
  readonly debtCandidates = signal<CustomerView[]>([]);
  readonly debtLookupError = signal<string | null>(null);
  debtLookupName = '';
  debtLookupPhone = '';
  readonly debtCustomerMissing = computed(
    () => this.paymentMethod() === 'DEBT' && !this.debtCustomer(),
  );
  readonly page = signal(0);
  readonly total = signal(0);
  private readonly refresh = signal(0);

  /** Quản lý chuyển tab trên giao diện Mobile và Tablet (< xl) */
  readonly activeMobileTab = signal<'CATALOG' | 'CART' | 'PAYMENT'>('CATALOG');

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

    // 2. Thu ngân: Bắt buộc có capability ORDER_PAYMENT_CONFIRM_OWN; không dùng quyền rộng PAYMENT_OPERATION cho cổng OWN
    const hasOwnCapability = this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN);
    if (!hasOwnCapability) {
      return {
        canConfirm: false,
        status: 'DENIED_NO_OWN_CAPABILITY',
        reason:
          'Tài khoản thu ngân chưa được cấp quyền xác nhận tiền mặt (yêu cầu quyền ORDER_PAYMENT_CONFIRM_OWN). Đang chờ Quản lý cấp quyền hoặc duyệt thanh toán.',
      };
    }

    // 3. Thu ngân: Đối chiếu định danh người tạo tin cậy từ dữ liệu backend (cashierKeycloakUserId)
    const creatorUserId = ord.cashierKeycloakUserId;
    const currentUserId = this.authorization.subjectId();

    if (!creatorUserId) {
      // Backend chưa cung cấp định danh người tạo: TUYỆT ĐỐI không dùng ORDER_CREATE để tự suy đoán
      return {
        canConfirm: false,
        status: 'DENIED_NO_CREATOR_DATA',
        reason:
          'Máy chủ chưa cung cấp mã người tạo đơn để xác minh Own-Order. Yêu cầu Quản lý duyệt thanh toán.',
      };
    }

    // 4. Đối chiếu creator với actor hiện tại
    const isCreator = !!currentUserId && creatorUserId === currentUserId;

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
  private readonly workspaceKey = computed(() => {
    const merchant = this.authorization.merchantId();
    const member = this.authorization.membershipId();
    const subject = this.authorization.subjectId();
    const store = this.storeContext.currentStoreId();
    return this.authorization.ready() && merchant && member && subject && store
      ? JSON.stringify([merchant, this.authorization.membershipDomain(), member, subject, store]) : '';
  });
  private readonly cashContextKey = computed(() => {
    const key = this.workspaceKey();
    return key && (this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM)
      || this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN)) ? key : '';
  });
  readonly cashAccounts = computed(() =>
    this.cashContextKey() && this.cashLoadedKey() === this.cashContextKey()
      ? this.loadedCashAccounts() : []);
  readonly cashConfirmationPending = computed(() => this.pos.attempt()?.cashConfirmationPending === true);
  readonly cashConfirmationAccountId = computed(() => this.pos.attempt()?.cashConfirmationAccountId ?? '');
  readonly canSubmitCash = computed(() => this.canConfirm() && !!this.workspaceKey()
    && !this.submitting() && !this.cashLoading() && !this.cashError()
    && !this.cashConfirmationPending()
    && this.cashAccounts().some(account => account.id === this.cashAccountId())
    && (!this.cashConfirmationAccountId() || this.cashConfirmationAccountId() === this.cashAccountId()));
  readonly lifecycle = computed(() => {
    const order = this.order();
    if (!order) return null;
    return {
      hasIncompleteFulfillmentWarning: ['PAID', 'COMPLETED', 'FULFILLED'].includes(order.status)
        && order.inventoryFulfillmentMode === 'RESERVATION'
        && order.inventoryFulfillmentStatus === 'PENDING_COMMIT',
    };
  });
  private paymentResponseCurrent(key: string, orderId: string, attemptKey: string): boolean {
    return !!key && key === this.workspaceKey() && this.order()?.id === orderId
      && this.pos.attempt()?.key === attemptKey;
  }

  readonly canFinish = computed(() =>
    ['PAID', 'FULFILLED', 'COMPLETED', 'CANCELLED', 'FAILED', 'EXPIRED'].includes(
      this.order()?.status ?? '',
    ),
  );

  readonly isOwnOrder = computed(() => {
    const ord = this.order();
    const currentUserId = this.authorization.subjectId();
    return (
      !!ord?.cashierKeycloakUserId && !!currentUserId && ord.cashierKeycloakUserId === currentUserId
    );
  });

  readonly canPrintReceipt = computed(() => {
    const ord = this.order();
    if (!ord || !this.sameStore() || !this.workspaceKey() || this.cashConfirmationPending()) return false;
    // 1. Quản lý có ORDER_DIRECTORY: cho phép in phiếu theo chính sách quản lý (hỗ trợ PAID, FULFILLED, COMPLETED)
    if (this.authorization.can(this.permissions.ORDER.DIRECTORY)) {
      return ['PAID', 'FULFILLED', 'COMPLETED'].includes(ord.status);
    }
    // 2. Thu ngân (chỉ có capability CONFIRM_OWN): Backend OWN receipt hiện TẠM THỜI CHỈ CHẤP NHẬN Order PAID + CASH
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
    const hasOrderRead = this.authorization.can(this.permissions.ORDER.DIRECTORY);
    const hasOwn =
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) && this.isOwnOrder();

    if (!hasOrderRead && hasOwn && (ord.status === 'FULFILLED' || ord.status === 'COMPLETED')) {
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
    this.cartItems().reduce((sum, i) => sum + i.quantity * this.cartUnitPrice(i), 0),
  );
  readonly totalCartCount = computed(() =>
    this.cartItems().reduce((sum, item) => sum + item.quantity, 0),
  );
  readonly validTotal = computed(
    () => Number.isSafeInteger(this.cartTotal()) && this.cartTotal() > 0,
  );
  private readonly query = computed(() => ({
    contextKey: this.workspaceKey(),
    allowed: this.authorization.canAccess(POS_ACCESS_POLICY),
    storeId: this.storeContext.currentStoreId(),
    keyword: this.keyword(),
    page: this.page(),
    refresh: this.refresh(),
  }));

  constructor() {
    this.restoreParkedOrders();
    let previousWorkspace = '';
    effect(() => {
      const key = this.workspaceKey();
      untracked(() => {
        if (key === previousWorkspace) return;
        previousWorkspace = key;
        this.products.set([]);
        this.total.set(0);
        this.cartItems.set([]);
        this.page.set(0);
        this.keyword.set('');
        this.activeMobileTab.set('CATALOG');
        this.debtCustomer.set(null);
        this.debtCandidates.set([]);
        this.closeReceiptModal();
        this.closeParkedModal();
        this.actionError.set(null);
        this.restoreParkedOrders();
      });
    });

    effect(() => {
      const attempt = this.pos.attempt();
      if (attempt) untracked(() => this.activeMobileTab.set('PAYMENT'));
    });

    effect(onCleanup => {
      const key = this.cashContextKey();
      this.cashRetry();
      untracked(() => {
        this.cashLoadedKey.set('');
        this.loadedCashAccounts.set([]);
        this.cashAccountId.set('');
        this.cashError.set(null);
        this.cashLoading.set(false);
        if (!key) return;
        const storeId = this.storeContext.currentStoreId();
        this.cashLoading.set(true);
        let received = false;
        const current = () => this.cashContextKey() === key;
        const subscription = this.money.listPosCashAccounts().pipe(timeout(20000)).subscribe({
          next: accounts => {
            if (!current()) return;
            received = true;
            if (!Array.isArray(accounts)) {
              this.cashError.set('Phản hồi danh sách quỹ tiền mặt không hợp lệ.');
              this.cashLoading.set(false);
              return;
            }
            const cash = accounts.filter(account => account && account.id
              && account.status === 'ACTIVE' && account.accountType === 'CASH'
              && (account.storeId == null || account.storeId === storeId));
            this.loadedCashAccounts.set(cash);
            this.cashLoadedKey.set(key);
            const previousAccount = this.cashConfirmationAccountId();
            if (previousAccount) {
              if (cash.some(account => account.id === previousAccount)) this.cashAccountId.set(previousAccount);
              else this.cashError.set('Quỹ của lần xác nhận trước không còn hợp lệ. Cần quản lý đối soát.');
            } else if (cash.length === 1) this.cashAccountId.set(cash[0].id);
            this.cashLoading.set(false);
          },
          error: () => {
            if (current()) {
              this.cashLoading.set(false);
              this.cashError.set('Không tải được quỹ tiền mặt. Vui lòng thử lại.');
            }
          },
          complete: () => {
            if (current()) {
              this.cashLoading.set(false);
              if (!received) this.cashError.set('Chưa nhận được danh sách quỹ tiền mặt.');
            }
          },
        });
        onCleanup(() => subscription.unsubscribe());
      });
    });

    toObservable(this.query)
      .pipe(
        switchMap((q) => {
          if (!q.contextKey || !q.allowed || !q.storeId) {
            this.isLoading.set(false);
            return of({ content: [], totalElements: 0 });
          }
          this.isLoading.set(true);
          this.errorMessage.set(null);
          return this.pos.getProducts(q.storeId, q.keyword, q.page).pipe(
            filter(() => this.query() === q),
            catchError((err) => {
              if (this.query() !== q) return of({ content: [], totalElements: 0 });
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
    const userId = this.authorization.membershipId();
    const merchantId = this.authorization.merchantId();
    const storeId = this.storeContext.currentStoreId();
    if (!this.workspaceKey() || !userId || !merchantId || !storeId) return null;
    return `${PARKED_ORDERS_STORAGE_PREFIX}_${merchantId}_${this.authorization.membershipDomain() ?? ''}_${userId}_${storeId}_${this.authorization.subjectId()}`;
  }

  retryCashAccounts(): void {
    this.cashRetry.update(value => value + 1);
  }

  private restoreParkedOrders() {
    const key = this.getStorageKey();
    if (!key) {
      this.parkedOrders.set([]);
      return;
    }
    try {
      const current = sessionStorage.getItem(key);
      const legacyKey = `${PARKED_ORDERS_STORAGE_PREFIX}_${this.authorization.merchantId()}_${this.storeContext.currentStoreId()}_${this.authorization.membershipId()}`;
      const raw = current ?? sessionStorage.getItem(legacyKey);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (Array.isArray(parsed)) {
          const currentStoreId = this.storeContext.currentStoreId();
          const valid = parsed.filter(
            (o) => o && typeof o.id === 'string' && o.storeId === currentStoreId
              && (current !== null || o.createdByUserId === this.authorization.subjectId()),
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
  pricedSellingUnits(product: PosProduct): PosSellingUnit[] {
    return (product.sellingUnits ?? []).filter(unit => unit.priceConfigured === true
      && unit.currencyCode === 'VND' && unit.effectivePrice != null
      && Number.isSafeInteger(unit.effectivePrice) && unit.effectivePrice > 0
      && Number.isFinite(unit.conversionFactor) && unit.conversionFactor > 0);
  }
  cartUnitPrice(item: PosCartItem): number {
    if (!item.sellingUnitCode) return item.product.effectiveDisplayPrice;
    return this.pricedSellingUnits(item.product).find(unit => unit.unitCode === item.sellingUnitCode)
      ?.effectivePrice ?? NaN;
  }
  cartConversion(item: PosCartItem): number {
    return this.pricedSellingUnits(item.product).find(unit => unit.unitCode === item.sellingUnitCode)
      ?.conversionFactor ?? 1;
  }
  /**
   * Khuyến mãi đã chốt của một dòng đơn (snapshot checkout/frozen,
   * Đợt 5): giá gốc/giảm/giá sau/tên chương trình đúng đơn vị đã
   * quét, cờ chạm trần pháp lý 50%. Không đánh giá lại chương trình
   * sống nên đơn cũ giữ nguyên snapshot; giỏ chưa tạo đơn chưa có
   * số giảm vì Backend chốt khi tạo đơn theo đúng đơn vị bán.
   */
  promotionDisplay(item: OrderItemResponse): PosPromotionDisplay | null {
    return posPromotionDisplay(item);
  }
  selectCartUnit(id: string, unitCode: string): void {
    if (this.locked()) return;
    this.cartItems.update(items => items.map(item =>
      item.product.productId === id && (!unitCode || this.pricedSellingUnits(item.product).some(unit => unit.unitCode === unitCode))
        ? { ...item, sellingUnitCode: unitCode || undefined } : item));
  }
  addToCart(product: PosProduct) {
    if (this.locked() || !this.workspaceKey() || !this.authorization.canAccess(POS_ACCESS_POLICY)
        || product.storeId !== this.storeContext.currentStoreId()
        || (product.restrictedStoreId && product.restrictedStoreId !== product.storeId)
        || product.productStatus !== 'ACTIVE' || product.currencyCode !== 'VND'
        || !Number.isSafeInteger(product.effectiveDisplayPrice) || product.effectiveDisplayPrice <= 0) return;
    if (product.productKind !== 'GOODS' && product.productKind !== 'SERVICE') {
      this.actionError.set('Cần phân loại sản phẩm trước khi bán.');
      return;
    }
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
  setPaymentMethod(method: 'CASH' | 'DEBT') {
    if (this.locked()) return;
    this.paymentMethod.set(method);
    this.actionError.set(null);
  }
  lookupDebtCustomer() {
    this.debtLookupError.set(null);
    if (!this.debtLookupName.trim() || !this.debtLookupPhone.trim()) {
      this.debtLookupError.set('Nhập tên và số điện thoại để tra cứu khách ghi nợ.');
      return;
    }
    this.customers.lookup(this.debtLookupName.trim(), this.debtLookupPhone.trim()).subscribe({
      next: (r) => {
        const all = [...(r.exactMatches ?? []), ...(r.samePhoneDifferentName ?? [])];
        this.debtCandidates.set(all);
        if (!all.length) this.debtLookupError.set('Không tìm thấy khách trong doanh nghiệp hiện tại.');
        else if (all.length === 1) this.pickDebtCustomer(all[0]);
      },
      error: (e) => this.debtLookupError.set(e?.error?.message ?? 'Tra cứu khách thất bại.'),
    });
  }
  pickDebtCustomer(customer: CustomerView) {
    this.debtCustomer.set(customer);
    this.debtCandidates.set([]);
    this.actionError.set(null);
  }
  clearDebtCustomer() {
    if (!this.locked()) this.debtCustomer.set(null);
  }
  onCheckout() {
    if (
      !this.authorization.canAccess(POS_ACCESS_POLICY)
    )
      return;
    const storeId = this.storeContext.currentStoreId();
    if (this.submitting() || !this.workspaceKey() || !storeId || !this.sameStore()) return;
    if (!this.pos.attempt() && this.debtCustomerMissing()) {
      this.actionError.set('Đơn ghi sổ nợ (DEBT) bắt buộc chọn khách hàng trước khi tạo đơn.');
      return;
    }
    if (this.order()) return;
    if (
      !this.pos.attempt() &&
      (!this.cartItems().length ||
        !this.validTotal() ||
        this.cartItems().some(
          (i) =>
            !Number.isSafeInteger(i.quantity) || i.quantity <= 0 || i.product.storeId !== storeId
            || (i.product.productKind !== 'GOODS' && i.product.productKind !== 'SERVICE')
            || !Number.isSafeInteger(this.cartUnitPrice(i)) || this.cartUnitPrice(i) <= 0,
        ))
    )
      return;
    this.submitting.set(true);
    this.actionError.set(null);
    this.pos
      .checkout({
        storeId,
        paymentMethod: this.paymentMethod(),
        ...(this.paymentMethod() === 'DEBT' && this.debtCustomer() ? { customerId: this.debtCustomer()!.id } : {}),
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
        error: () =>
          this.actionError.set(
            'Chưa xác định được kết quả tạo đơn. Thử lại sẽ gửi đúng nội dung và khóa ban đầu. Không tạo giao dịch mới.',
          ),
      });
  }

  refreshOrder() {
    if (!this.sameStore()) return;
    const order = this.order();
    const key = this.workspaceKey();
    const attemptKey = this.pos.attempt()?.key;
    if (!order || !key || !attemptKey || this.submitting()) return;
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
            if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
            if (result.id !== order.id || result.storeId !== this.storeContext.currentStoreId()) {
              this.actionError.set('Phản hồi trạng thái không khớp đơn hàng đang đối soát.'); return;
            }
            try {
              this.pos.recordOrder(result);
              this.reconcileCashConfirmation(result);
            } catch {
              this.actionError.set('Không thể lưu trạng thái đối soát hợp lệ. Giữ nguyên giao dịch.'); return;
            }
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
            if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
            if (statusRes.orderId !== order.id || statusRes.storeId !== this.storeContext.currentStoreId()
                || statusRes.cashierKeycloakUserId !== this.authorization.subjectId()) {
              this.actionError.set('Phản hồi trạng thái không khớp đơn hàng hoặc người tạo.'); return;
            }
            const updatedOrder: OrderResponse = {
              ...order,
              status: statusRes.orderStatus,
              totalAmount: Number(statusRes.totalAmount),
              totalAmountString: statusRes.totalAmount,
              currencyCode: statusRes.currencyCode,
              paymentMethod: statusRes.paymentMethod,
              inventoryFulfillmentMode: statusRes.inventoryFulfillmentMode ?? undefined,
              inventoryFulfillmentStatus: statusRes.inventoryFulfillmentStatus ?? undefined,
              reservationId: statusRes.reservationId ?? undefined,
              inventoryFulfillmentError: statusRes.inventoryFulfillmentError ?? undefined,
            };
            try {
              this.pos.recordOrder(updatedOrder);
              this.reconcileCashConfirmation(updatedOrder);
            } catch {
              this.actionError.set('Không thể lưu trạng thái đối soát hợp lệ. Giữ nguyên giao dịch.'); return;
            }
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
    if (!this.authorization.canAccess(POS_ACCESS_POLICY) || this.submitting() || !this.sameStore() || this.order()) return;
    const key = this.workspaceKey();
    const attemptKey = this.pos.attempt()?.key;
    if (!key || !attemptKey) return;
    const current = () => key === this.workspaceKey() && this.pos.attempt()?.key === attemptKey;
    this.submitting.set(true);
    this.actionError.set(null);
    this.pos.inspectCheckout().pipe(
      switchMap(result => {
        if (!current() || !result.orderId) return EMPTY;
        const orderId = result.orderId;
        const read = this.authorization.can(this.permissions.ORDER.DIRECTORY)
          ? this.orders.getOrder(orderId)
          : this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN)
            ? this.orders.getOwnOrder(orderId) : null;
        if (!read) {
          this.actionError.set('Đã có kết quả Order. Thử lại checkout với khóa và nội dung ban đầu để nhận lại đơn; không tạo giao dịch mới.');
          return EMPTY;
        }
        return read.pipe(map(order => {
          if (order.id !== orderId || order.storeId !== this.storeContext.currentStoreId()) throw new Error('INVALID_ORDER_CONTEXT');
          return order;
        }));
      }),
      finalize(() => this.submitting.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: order => {
        if (!current()) return;
        try { this.pos.recordOrder(order); }
        catch { this.actionError.set('Phản hồi đơn không hợp lệ. Giữ nguyên checkout để đối chiếu.'); }
      },
      error: () => { if (current()) this.actionError.set('Không thể đối chiếu checkout. Giữ nguyên yêu cầu để thử lại an toàn.'); },
    });
  }

  discardFailed() {
    if (this.submitting() || !this.sameStore() || this.pos.resolution()?.status !== 'FAILED'
        || this.pos.resolution()?.canDiscard !== true) return;
    this.pos.discardFailed();
    this.cartItems.set([]);
    this.paymentMethod.set('CASH');
    this.debtCustomer.set(null);
    this.actionError.set(null);
  }

  private reconcileCashConfirmation(order: OrderResponse): void {
    if ((this.cashConfirmationPending() || this.cashConfirmationAccountId())
        && ['AWAITING_PAYMENT', 'PAID', 'COMPLETED', 'FULFILLED', 'CANCELLED', 'FAILED', 'EXPIRED'].includes(order.status)) {
      this.pos.setCashConfirmationPending(order.id, false);
    }
  }

  confirmDirectPayment() {
    if (!this.canSubmitCash()) return;
    const order = this.order();
    const key = this.workspaceKey();
    const attemptKey = this.pos.attempt()?.key;
    if (!order || !key || !attemptKey || order.status !== 'AWAITING_PAYMENT' || !this.sameStore()) return;
    const accountId = this.cashAccountId();
    // Persist first. If the browser cannot save recovery state, do not send money confirmation.
    try {
      if (!this.pos.setCashConfirmationPending(order.id, true, accountId)) return;
    } catch {
      this.actionError.set('Không thể lưu trạng thái đối soát. Chưa gửi yêu cầu xác nhận.'); return;
    }
    this.submitting.set(true);
    this.actionError.set(null);
    this.orders
      .confirmDirectPayment(order.id, 'CASH', accountId)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
          // Tuyệt đối không báo PAID trước khi backend trả kết quả thành công hợp lệ
          if (
            result && result.id === order.id && result.storeId === order.storeId
            && result.paymentMethod === 'CASH' && Number.isSafeInteger(result.totalAmount)
            && result.totalAmount === order.totalAmount &&
            (result.status === 'PAID' ||
              result.status === 'COMPLETED' ||
              result.status === 'FULFILLED')
          ) {
            try {
              this.pos.recordOrder(result);
              this.pos.setCashConfirmationPending(order.id, false);
              this.removeParkedOrder(result.id);
            } catch {
              this.actionError.set('Máy chủ đã phản hồi nhưng không thể lưu kết quả tại quầy. Kiểm tra trạng thái trước khi tiếp tục.');
            }
          } else {
            this.actionError.set(
              'Máy chủ phản hồi trạng thái chưa hoàn tất: ' + (result?.status || 'UNKNOWN'),
            );
          }
        },
        error: (err) => {
          if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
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
    const key = this.workspaceKey();
    const attemptKey = this.pos.attempt()?.key;
    if (!this.canCancel() || this.cashConfirmationPending() || !key || !attemptKey) return;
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
          if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
          if (result.id !== order.id || result.storeId !== order.storeId || result.status !== 'CANCELLED') {
            this.actionError.set('Chưa xác minh được kết quả hủy đơn. Kiểm tra trạng thái.'); return;
          }
          try { this.pos.recordOrder(result); this.removeParkedOrder(result.id); }
          catch { this.actionError.set('Không thể lưu kết quả hủy. Kiểm tra trạng thái.'); }
        },
        error: (err) => {
          if (!this.paymentResponseCurrent(key, order.id, attemptKey)) return;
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
    if (this.submitting() || this.cashConfirmationPending() || !this.sameStore() || !this.workspaceKey()) return;
    const current = this.order();
    if (!current || current.status !== 'AWAITING_PAYMENT') return;
    if (current) {
      const currentUserId = this.authorization.subjectId();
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
    this.activeMobileTab.set('CATALOG');
    this.paymentMethod.set('CASH');
    this.debtCustomer.set(null);
    this.cartItems.set([]);
    this.actionError.set(null);
    this.retry();
  }

  newSale() {
    if (this.submitting() || this.cashConfirmationPending() || !this.sameStore()) return;
    if (this.order()?.status === 'AWAITING_PAYMENT') {
      this.parkCurrentOrderAndContinue();
      return;
    }
    if (!this.canFinish()) return;
    this.pos.finish();
    this.activeMobileTab.set('CATALOG');
    this.paymentMethod.set('CASH');
    this.debtCustomer.set(null);
    this.cartItems.set([]);
    this.actionError.set(null);
    this.retry();
  }

  // --- Quản lý Modal In phiếu bán hàng tại quầy ---
  openReceiptModal() {
    if (!this.canPrintReceipt()) return;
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
    const currentUserId = this.authorization.subjectId();
    return !!order.createdByUserId && !!currentUserId && order.createdByUserId === currentUserId;
  }

  resumeParkedOrder(parked: ParkedOrder) {
    const key = this.workspaceKey();
    if (this.submitting() || !key || parked.storeId !== this.storeContext.currentStoreId()) return;
    const current = () => key === this.workspaceKey() && !this.pos.attempt();
    if (this.pos.attempt()) {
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
            if (!current()) return;
            if (order.id !== parked.id || order.storeId !== parked.storeId) { this.actionError.set('Phản hồi không khớp đơn tạm giữ.'); return; }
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
            if (!current()) return;
            if (statusRes.orderId !== parked.id || statusRes.storeId !== parked.storeId
                || statusRes.cashierKeycloakUserId !== this.authorization.subjectId()) {
              this.actionError.set('Phản hồi không khớp đơn tạm giữ.'); return;
            }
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
              totalAmount: Number(statusRes.totalAmount),
              totalAmountString: statusRes.totalAmount,
              currencyCode: statusRes.currencyCode,
              status: statusRes.orderStatus,
              storeId: parked.storeId,
              createdAt: parked.createdAt,
              paymentMethod: statusRes.paymentMethod,
              cashierKeycloakUserId: statusRes.cashierKeycloakUserId,
              inventoryFulfillmentMode: statusRes.inventoryFulfillmentMode ?? undefined,
              inventoryFulfillmentStatus: statusRes.inventoryFulfillmentStatus ?? undefined,
              reservationId: statusRes.reservationId ?? undefined,
              inventoryFulfillmentError: statusRes.inventoryFulfillmentError ?? undefined,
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
    const key = this.workspaceKey();
    if (!key || parked.storeId !== this.storeContext.currentStoreId()) return;
    if (this.authorization.can(this.permissions.ORDER.DIRECTORY)) {
      this.orders
        .getOrder(parked.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (fresh) => {
            if (key !== this.workspaceKey() || fresh.id !== parked.id || fresh.storeId !== parked.storeId) return;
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
            if (key !== this.workspaceKey() || fresh.orderId !== parked.id || fresh.storeId !== parked.storeId
                || fresh.cashierKeycloakUserId !== this.authorization.subjectId()) return;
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
