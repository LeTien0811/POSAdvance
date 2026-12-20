import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  HostListener,
  ViewChild,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import {
  Observable,
  Subject,
  catchError,
  concatMap,
  debounceTime,
  defer,
  distinctUntilChanged,
  finalize,
  map,
  of,
  switchMap,
  tap,
} from 'rxjs';
import { Router } from '@angular/router';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import { PosCatalogApi } from './pos-catalog.api';
import {
  PosCatalogCategory,
  PosCatalogItem,
  PosScanResult,
  PosUnitOption,
  isServiceItem,
} from './pos-catalog.types';
import { mapPosError, posErrorCode, sellableReasonMessage, taxBlockedCode } from './pos-error-mapper';
import { PosCartApi, newRequestKey } from './pos-cart.api';
import {
  PosCartLine,
  PosCartView,
  PosCustomerDetails, PosCustomerLookup, PosPayment, PosPaymentMethod,
  isEditableCart,
  isFrozenCart,
} from './pos-cart.types';
import {
  PosCartComponent,
  PosCartQuantityChange,
} from './components/pos-cart.component';
import {
  PosProductCardComponent,
  formatPosPrice,
  formatPosQuantity,
  unitLabel,
} from './components/pos-product-card.component';

import { PosStorePickerComponent, savePosStorePreference } from './components/pos-store-picker.component';
import { OrderReceiptComponent } from '../orders/components/order-receipt/order-receipt.component';
import { PosCheckoutComponent, PosCompletedSale } from './components/pos-checkout.component';
import { PosPendingAttempt, clearPosAttempt, readPosAttempt, savePosAttempt } from './pos-checkout-attempt';
import { PAYMENT_LABEL, minorUnits, validatePosPayments } from './pos-payment';

const PAGE_SIZE = 24;
/** Spotlight tự ẩn sau 6 giây; quét mới tính lại hẹn giờ. */
const SPOTLIGHT_LIFE_MS = 6000;

type CartCommand =
  | { kind: 'scan'; storeId: string; code: string; epoch: number }
  | {
      kind: 'add';
      storeId: string;
      productId: string;
      unitCode: string;
      requestKey: string;
      epoch: number;
    }
  | {
      kind: 'quantity';
      storeId: string;
      lineId: string;
      quantity: number;
      unitCode: string;
      epoch: number;
    }
  | { kind: 'remove'; storeId: string; lineId: string; epoch: number }
  | { kind: 'cancel'; storeId: string; epoch: number }
  | { kind: 'checkout-flow'; storeId: string; epoch: number; run: (command: ScopedCommand) => Observable<unknown> };

type ScopedCommand = CartCommand & { scope: string };

/**
 * Màn bán hàng mới (6B-1b nối giỏ server): lưới sản phẩm trái, giỏ
 * phải. Đọc catalog dùng switchMap; mọi lệnh giỏ kể cả quét mã đi
 * chung một hàng đợi concatMap để quét nhanh không mất mã, mỗi lệnh
 * đọc expectedVersion mới nhất ngay trước khi gửi. Lệnh gặp 409 thì
 * tăng queueEpoch hủy lệnh xếp sau và nạp lại giỏ. Frontend không
 * tự tính tiền; Backend tính giá/khuyến mãi/VAT/tổng.
 */
@Component({
  selector: 'app-pos',
  standalone: true,
  imports: [PosProductCardComponent, PosCartComponent, PosCheckoutComponent, PosStorePickerComponent, OrderReceiptComponent],
  templateUrl: './pos.page.html',
  styleUrl: './pos.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class PosPage {
  private readonly api = inject(PosCatalogApi);
  private readonly cartApi = inject(PosCartApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild('scanInput') private scanInput?: ElementRef<HTMLInputElement>;

  readonly categories = signal<PosCatalogCategory[]>([]);
  readonly items = signal<PosCatalogItem[]>([]);
  readonly totalElements = signal(0);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly searchInput = signal('');
  readonly keyword = signal('');
  readonly categoryId = signal<string | null>(null);
  readonly page = signal(0);
  readonly scanResult = signal<PosScanResult | null>(null);
  /** Tăng mỗi lần quét trúng để thanh đếm ngược chạy lại từ đầu. */
  readonly spotlightKey = signal(0);
  readonly scanning = signal(false);
  readonly cart = signal<PosCartView | null>(null);
  readonly cartLoading = signal(false);
  readonly cartBusy = signal(false);
  readonly checkoutWorking = signal(false);
  readonly visitedPosStore = signal(false);
  readonly checkoutIssue = signal<string | null>(null);
  readonly pendingSale = signal<PosPendingAttempt | null>(null);
  readonly saleDone = signal<PosCompletedSale | null>(null);
  readonly saleBlocked = computed(() => !!this.pendingSale() || !!this.saleDone());
  readonly mayReleaseAttempt = computed(() => {
    const attempt = this.pendingSale();
    const cart = this.cart();
    return !!attempt && cart?.id === attempt.cartId && cart.preparationId === attempt.preparationId
      && cart.version === attempt.version && isFrozenCart(cart);
  });
  readonly customerLookup = signal<PosCustomerLookup | null>(null);
  readonly customerIssue = signal<string | null>(null);
  readonly customerName = signal<string | null>(null);
  private customerSeq = 0;
  private customerDraft: PosCustomerDetails | null = null;
  readonly cartNotice = signal<string | null>(null);
  /** Banner chặn bán vì thuế (chưa cấu hình/trực tiếp chưa mở bán). */
  readonly taxBlocked = signal<{ code: string; message: string } | null>(null);
  readonly taxConfigBusy = signal(false);
  readonly taxConfigError = signal<string | null>(null);
  readonly frozenRemaining = signal<number | null>(null);
  readonly selectedProductId = signal<string | null>(null);
  readonly expandedProductId = signal<string | null>(null);
  private readonly refresh = signal(0);

  /** Chỉ ngữ cảnh Điểm Kinh Doanh mới có storeId cho POS. */
  readonly storeId = computed(() =>
    this.storeContext.contextType() === 'STORE'
      ? this.storeContext.currentStoreId()
      : null,
  );
  readonly contextReady = computed(() => this.authorization.ready());
  /** Kiểm tra lại quyền tại đúng Điểm hiện tại, kể cả sau khi đổi Điểm. */
  readonly canOperate = computed(() => {
    const storeId = this.storeId();
    return (
      !!storeId &&
      this.authorization.canAtStore(PERMISSIONS.ORDER.POS_OPERATION, storeId)
    );
  });
  readonly cartFrozen = computed(() => isFrozenCart(this.cart()));
  /**
   * Chỉ hiện nút Cấu hình thuế khi tập quyền hiệu lực có cả quyền
   * xem (mở trang) lẫn quyền quản lý (lưu cấu hình); thu ngân chỉ
   * thấy hướng dẫn liên hệ quản lý/chủ Chuỗi Kinh Doanh.
   */
  readonly canConfigureTax = computed(() => {
    const codes = this.authorization.permissionCodes();
    return (
      codes.has(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW) &&
      codes.has(PERMISSIONS.ACCOUNTING.TAX_PROFILE_MANAGEMENT)
    );
  });
  readonly totalPages = computed(() =>
    Math.max(1, Math.ceil(this.totalElements() / PAGE_SIZE)),
  );
  readonly scannedUnit = computed<PosUnitOption | null>(() => {
    const result = this.scanResult();
    if (!result) {
      return null;
    }
    return (
      result.item.units.find(
        (unit) => unit.unitCode === result.scannedUnitCode,
      ) ?? null
    );
  });

  private catalogSeq = 0;
  private spotlightTimer: ReturnType<typeof setTimeout> | null = null;
  private frozenTimer: ReturnType<typeof setInterval> | null = null;
  private queueEpoch = 0;
  private cancelPending = false;
  private pendingCommands = 0;
  private readonly searchInput$ = new Subject<string>();
  private readonly command$ = new Subject<ScopedCommand>();
  private previousScope: string | undefined;

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.clearSpotlightTimer();
      this.clearFrozenTimer();
    });

    // Đổi Điểm: reset đồng bộ bộ lọc/kết quả quét trước khi gọi lại API,
    // không giữ danh mục hay sản phẩm của Điểm cũ.
    effect(() => {
      const scope = this.actorScope();
      if (this.previousScope === scope) return;
      if (this.previousScope !== undefined) {
        untracked(() => {
          this.categoryId.set(null);
          this.keyword.set('');
          this.searchInput.set('');
          this.page.set(0);
          this.closeScanResult();
          this.selectedProductId.set(null);
          this.expandedProductId.set(null);
          this.queueEpoch++;
          this.cancelPending = false;
          this.cart.set(null);
          this.cartNotice.set(null);
          this.checkoutWorking.set(false);
          this.checkoutIssue.set(null);
          this.saleDone.set(null);
          this.customerName.set(null);
          this.forgetCustomer();
          this.taxBlocked.set(null);
          this.taxConfigError.set(null);
          this.setFrozenRemaining(null);
          this.items.set([]);
          this.categories.set([]);
          this.totalElements.set(0);
        });
      }
      this.previousScope = scope;
      untracked(() => {
        this.pendingSale.set(scope ? readPosAttempt(scope) : null);
        if (scope) {
          this.visitedPosStore.set(true);
          savePosStorePreference(
            this.authorization.subjectId?.() ?? '', this.authorization.merchantId() ?? '',
            this.authorization.membershipId?.() ?? '', this.storeId() ?? '',
          );
        }
      });
    });

    this.searchInput$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((value) => {
        this.page.set(0);
        this.keyword.set(value.trim());
      });

    const categoryRequest = computed(() => ({
      storeId: this.storeId(),
      canOperate: this.canOperate(),
      ready: this.contextReady(),
      refresh: this.refresh(),
    }));
    toObservable(categoryRequest)
      .pipe(
        switchMap(({ storeId, canOperate, ready }) => {
          if (!ready || !storeId || !canOperate) {
            this.categories.set([]);
            return of<PosCatalogCategory[]>([]);
          }
          return this.api.categories(storeId).pipe(
            catchError((error: unknown) => {
              this.errorMessage.set(
                mapPosError(error, 'Không tải được danh mục. Vui lòng thử lại.'),
              );
              return of<PosCatalogCategory[]>([]);
            }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((categories) => this.categories.set(categories));

    const catalogRequest = computed(() => ({
      storeId: this.storeId(),
      canOperate: this.canOperate(),
      ready: this.contextReady(),
      keyword: this.keyword(),
      categoryId: this.categoryId(),
      page: this.page(),
      refresh: this.refresh(),
    }));
    toObservable(catalogRequest)
      .pipe(
        switchMap(({ storeId, canOperate, ready, keyword, categoryId, page }) => {
          if (!ready || !storeId || !canOperate) {
            this.items.set([]);
            this.totalElements.set(0);
            this.loading.set(false);
            return of(null);
          }
          const seq = ++this.catalogSeq;
          this.loading.set(true);
          this.errorMessage.set(null);
          return this.api
            .catalog({
              storeId,
              keyword: keyword || undefined,
              categoryId: categoryId ?? undefined,
              page,
              size: PAGE_SIZE,
            })
            .pipe(
              catchError((error: unknown) => {
                this.errorMessage.set(
                  mapPosError(
                    error,
                    'Không tải được danh sách sản phẩm. Vui lòng thử lại.',
                  ),
                );
                return of(null);
              }),
              // Chỉ request mới nhất mới tắt loading; finalize của
              // request cũ bị switchMap hủy không ghi đè trạng thái.
              finalize(() => {
                if (seq === this.catalogSeq) {
                  this.loading.set(false);
                }
              }),
            );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        if (result) {
          this.items.set(result.content);
          this.totalElements.set(result.totalElements);
        }
      });

    // Mở màn/F5/đổi Điểm: nạp giỏ hiện hành của đúng Điểm, kể cả
    // giỏ FROZEN; không tự hủy chốt giỏ của Điểm cũ.
    const cartRequest = computed(() => ({
      scope: this.actorScope(),
      storeId: this.storeId(),
      canOperate: this.canOperate(),
      ready: this.contextReady(),
    }));
    toObservable(cartRequest)
      .pipe(
        switchMap(({ scope, storeId, canOperate, ready }) => {
          if (!scope || !ready || !storeId || !canOperate) {
            this.cart.set(null);
            this.cartLoading.set(false);
            return of(null);
          }
          this.cartLoading.set(true);
          return this.cartApi.current(storeId).pipe(
            map((result) => ({ cart: result.cart, scope })),
            catchError(() => of(null)),
            finalize(() => { if (scope === this.actorScope()) this.cartLoading.set(false); }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        if (!result || result.scope !== this.actorScope() || this.saleDone()) return;
        const { cart } = result;
        // Chỉ nhận giỏ của Điểm đang chọn; không ghi đè giỏ vừa tạo
        // thêm món trong lúc lời gọi nạp giỏ ban đầu chưa về.
        const current = this.cart();
        if (
          (!cart && !current) ||
          (cart &&
            this.ownsCart(cart, result.scope) &&
            (!current || (current.id === cart.id && current.version <= cart.version)))
        ) {
          this.applyCart(cart);
        }
      });

    // Hàng đợi lệnh giỏ: quét -> thêm, bấm đơn vị, sửa/xóa/hủy chạy
    // tuần tự concatMap, không lệnh nào bị hủy mất như switchMap.
    this.command$
      .pipe(
        concatMap((command) => this.executeCommand(command)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe();
  }


  private enqueue(command: CartCommand): void {
    const scope = this.actorScope();
    if (!scope) return;
    this.pendingCommands++;
    this.cartBusy.set(true);
    this.command$.next({ ...command, scope });
  }

  private executeCommand(command: ScopedCommand): Observable<unknown> {
    // Lệnh xếp hàng trước điểm lỗi 409/hủy giỏ/đổi Điểm bị xả bỏ.
    if (!this.currentCommand(command)) {
      this.pendingCommands = Math.max(0, this.pendingCommands - 1);
      this.cartBusy.set(this.pendingCommands > 0);
      return of(null);
    }
    if (command.kind === 'scan') {
      this.scanning.set(true);
    }
    return defer(() => this.runCommand(command)).pipe(
      catchError((error: unknown) => {
        if (this.currentCommand(command)) this.handleCommandError(command, error);
        return of(null);
      }),
      finalize(() => {
        this.pendingCommands = Math.max(0, this.pendingCommands - 1);
        this.cartBusy.set(this.pendingCommands > 0);
        this.scanning.set(false);
        if (command.kind === 'checkout-flow' && command.scope === this.actorScope()) {
          this.checkoutWorking.set(false);
        }
        if (command.kind === 'cancel' && command.scope === this.actorScope()) {
          this.cancelPending = false;
        }
        if (command.kind === 'scan' || command.kind === 'add') {
          this.focusScanInput();
        }
      }),
    );
  }

  private runCommand(command: ScopedCommand): Observable<unknown> {
    if (command.kind !== 'checkout-flow' && (this.saleBlocked()
        || (command.kind !== 'scan' && this.cartFrozen()))) return of(null);
    switch (command.kind) {
      case 'checkout-flow': return command.run(command);
      case 'scan':
        return this.api.scan(command.storeId, command.code).pipe(
          switchMap((result) => {
            if (!this.currentCommand(command) || this.saleBlocked()) return of(null);
            this.scanResult.set(result);
            this.selectedProductId.set(result.item.productId);
            this.restartSpotlightTimer();
            const unit = result.item.units.find(
              (option) => option.unitCode === result.scannedUnitCode,
            );
            if (!result.effectiveSellable || !unit?.priceConfigured) {
              // Chưa bán được/chưa cấu hình giá: chỉ hiện lý do.
              return of(null);
            }
            if (this.cartFrozen()) {
              this.cartNotice.set(
                'Giỏ đang chốt nên chưa thêm được hàng. Hủy chốt ở bước thanh toán rồi quét lại.',
              );
              return of(null);
            }
            this.cartNotice.set(null);
            return this.addToCart(
              command,
              result.item.productId,
              result.scannedUnitCode,
              newRequestKey(),
            ).pipe(
              catchError((error: unknown) => {
                // Quét trúng nhưng thêm giỏ lỗi: giữ Spotlight, toast báo.
                (error as { fromCartAdd?: boolean }).fromCartAdd = true;
                throw error;
              }),
            );
          }),
        );
      case 'add':
        return this.addToCart(
          command,
          command.productId,
          command.unitCode,
          command.requestKey,
        );
      case 'quantity': {
        const cart = this.requireCart();
        return this.cartApi
          .quantity(cart.id, command.lineId, {
            expectedVersion: cart.version,
            quantity: command.quantity,
            unitCode: command.unitCode,
          })
          .pipe(tap((view: PosCartView) => this.applyCommandCart(command, view)));
      }
      case 'remove': {
        const cart = this.requireCart();
        return this.cartApi
          .remove(cart.id, command.lineId, cart.version)
          .pipe(tap((view: PosCartView) => this.applyCommandCart(command, view)));
      }
      case 'cancel': {
        const cart = this.cart();
        if (!cart) {
          return of(null);
        }
        return this.cartApi
          .cancel(cart.id, cart.version)
          .pipe(tap(() => { if (this.currentCommand(command)) this.applyCart(null); }));
      }
    }
  }

  /**
   * Thêm một đơn vị vào giỏ. Chưa có giỏ thì tạo trước và lưu ngay
   * vào state, để thêm món lỗi cũng không đẻ giỏ rác ở lần bấm sau.
   */
  private addToCart(
    command: ScopedCommand,
    productId: string,
    unitCode: string,
    requestKey: string,
  ): Observable<PosCartView | null> {
    const storeId = command.storeId;
    const existing = this.cart();
    const cart$ =
      existing && existing.storeId === storeId && isEditableCart(existing)
        ? of(existing)
        : this.cartApi
            .create(storeId, newRequestKey())
            .pipe(tap((view) => this.applyCommandCart(command, view)));
    return cart$.pipe(
      switchMap((cart) =>
        this.currentCommand(command) && this.ownsCart(cart, command.scope) ? this.cartApi.add(cart.id, {
          expectedVersion: cart.version,
          requestKey,
          productId,
          quantity: 1,
          unitCode,
        }) : of(null),
      ),
      tap(view => { if (view && this.applyCommandCart(command, view)) this.taxBlocked.set(null); }),
    );
  }

  private actorScope(): string {
    const store = this.storeId();
    const merchant = this.authorization.merchantId();
    if (!store || !merchant || !this.contextReady() || !this.canOperate()) return '';
    return JSON.stringify([
      merchant, store, this.authorization.subjectId?.() ?? '', this.authorization.membershipId?.() ?? '',
      this.authorization.membershipDomain?.() ?? '',
    ]);
  }

  private ownsCart(view: PosCartView, scope: string): boolean {
    return scope === this.actorScope() && view.storeId === this.storeId()
      && (!view.merchantId || view.merchantId === this.authorization.merchantId())
      && (!view.membershipId || view.membershipId === this.authorization.membershipId?.())
      && (!view.creatorId || view.creatorId === this.authorization.subjectId?.());
  }

  private currentCommand(command: ScopedCommand): boolean {
    return command.scope === this.actorScope() && command.epoch === this.queueEpoch;
  }

  private posAction(run: (command: ScopedCommand) => Observable<unknown>): void {
    const storeId = this.storeId();
    if (!storeId || !this.actorScope() || this.cartBusy() || this.cartLoading()) return;
    this.checkoutWorking.set(true);
    this.enqueue({ kind: 'checkout-flow', storeId, epoch: this.queueEpoch, run });
  }

  private checkoutMessage(error: unknown, fallback: string): string {
    const code = posErrorCode(error);
    switch (code) {
      case 'CART_FROZEN_EXPIRED': return 'Giỏ đã hết hạn giữ. Kiểm tra trạng thái và chốt lại nếu chưa bán.';
      case 'CART_CHECKOUT_IDEMPOTENCY_CONFLICT':
      case 'CART_ALREADY_CONSUMED': return 'Giao dịch không khớp yêu cầu hiện tại. Kiểm tra lại, không thu thêm tiền.';
      case 'CART_DEBT_CUSTOMER_REQUIRED': return 'Cần gắn khách trước khi ghi nợ.';
      case 'POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME': {
        const body = (error as { error?: { details?: { savedName?: unknown } } })?.error;
        const existing = body?.details?.savedName;
        return typeof existing === 'string'
          ? `Số điện thoại đã lưu với tên “${existing.slice(0, 200)}”. Không gắn khách.`
          : 'Số điện thoại đã lưu với tên khác. Không gắn khách.';
      }
      case 'CUSTOMER_AMBIGUOUS_MATCH': return 'Có nhiều hồ sơ trùng tên và số. Không gắn khách.';
      case 'CUSTOMER_PHONE_INVALID': return 'Số điện thoại không đúng định dạng.';
      case 'CUSTOMER_PHONE_REQUIRED': return 'Nhập số điện thoại.';
      case 'CUSTOMER_NAME_REQUIRED': return 'Nhập tên khách hàng.';
      default: return mapPosError(error, fallback);
    }
  }

  forgetCustomer(): void {
    this.customerSeq++;
    this.customerLookup.set(null);
    this.customerIssue.set(null);
    this.customerDraft = null;
  }

  findCustomer(customer: PosCustomerDetails): void {
    const cart = this.cart();
    if (!cart || !isEditableCart(cart) || cart.customerId || this.saleBlocked()) return;
    this.forgetCustomer();
    const seq = this.customerSeq;
    const normalized = { name: customer.name.trim(), phone: customer.phone.trim() };
    if (!normalized.name || !normalized.phone) return;
    this.posAction(command => this.cartApi.lookupCustomer(command.storeId, normalized).pipe(
      tap(result => {
        if (!this.currentCommand(command) || seq !== this.customerSeq || this.cart()?.id !== cart.id) return;
        this.customerDraft = normalized;
        this.customerLookup.set(result);
      }),
      catchError((error: unknown) => {
        if (this.currentCommand(command) && seq === this.customerSeq) {
          this.customerIssue.set(this.checkoutMessage(error, 'Chưa tra cứu được khách. Vui lòng thử lại.'));
        }
        return of(null);
      }),
    ));
  }

  attachCustomer(create: boolean): void {
    const lookup = this.customerLookup();
    const draft = this.customerDraft;
    const cart = this.cart();
    if (!lookup || !draft || !cart || !isEditableCart(cart) || cart.customerId || this.saleBlocked()) return;
    const exact = lookup.state === 'EXACT_MATCH' && lookup.customers.length === 1 ? lookup.customers[0] : null;
    if (create ? lookup.state !== 'NOT_FOUND' : !exact || exact.merchantId !== this.authorization.merchantId()) return;
    this.updateCustomer(cart, command => create
      ? this.cartApi.resolveCustomerForDebt(command.storeId, draft)
      : of({ customerId: exact!.id, name: exact!.name }));
  }

  removeCustomerFromCart(): void {
    const cart = this.cart();
    if (!cart?.customerId || !isEditableCart(cart) || this.saleBlocked()) return;
    this.updateCustomer(cart, () => of({ customerId: null, name: null }));
  }

  private updateCustomer(cart: PosCartView, resolve: (
    command: ScopedCommand,
  ) => Observable<{ customerId: string | null; name: string | null }>): void {
    this.posAction(command => resolve(command).pipe(
      switchMap(customer => !this.currentCommand(command) || this.cart()?.id !== cart.id
        ? of(null)
        : this.cartApi.customer(cart.id, cart.version, customer.customerId).pipe(
          tap(view => {
            if (!this.applyCommandCart(command, view)) return;
            this.customerName.set(customer.name);
            this.forgetCustomer();
          }),
        )),
      catchError((error: unknown) => {
        if (this.currentCommand(command)) {
          this.forgetCustomer();
          this.handleCommandError(command, error);
          this.customerIssue.set(this.checkoutMessage(error, 'Chưa gắn được khách vào giỏ. Hãy tra cứu lại.'));
        }
        return of(null);
      }),
    ));
  }

  freezeCart(): void {
    const cart = this.cart();
    if (!cart || !isEditableCart(cart) || !cart.lines.length || this.saleBlocked()) return;
    this.posAction(command => {
      this.checkoutIssue.set(null);
      return this.cartApi.freeze(cart.id, cart.version).pipe(
        switchMap(evidence => {
          if (!this.currentCommand(command)) return of(null);
          if (evidence.preparation.cartId !== cart.id) throw new Error('FROZEN_CART_MISMATCH');
          return this.cartApi.get(cart.id).pipe(tap(view => {
            if (view.status !== 'FROZEN' || view.preparationId !== evidence.preparation.id
              || view.version !== evidence.preparation.cartVersion || view.frozenOrderId !== evidence.frozenOrderId
              || view.totals?.payableTotal == null || minorUnits(view.totals.payableTotal) !== minorUnits(evidence.preparation.total)) {
              if (this.applyCommandCart(command, view)) this.checkoutIssue.set('Trạng thái giỏ đã thay đổi. Kiểm tra lại trước khi thanh toán.');
              return;
            }
            this.applyCommandCart(command, view);
          }));
        }),
        catchError((error: unknown) => {
          if (!this.currentCommand(command)) return of(null);
          this.checkoutIssue.set(this.checkoutMessage(error, 'Chưa xác minh được kết quả chốt giỏ.'));
          return this.cartApi.get(cart.id).pipe(
            tap(view => this.applyCommandCart(command, view)), catchError(() => of(null)),
          );
        }),
      );
    });
  }

  unfreezeCart(): void {
    const cart = this.cart();
    const attempt = this.pendingSale();
    if (!cart || !isFrozenCart(cart) || this.saleDone() || (attempt && !this.mayReleaseAttempt())) return;
    this.posAction(command => {
      this.checkoutIssue.set(null);
      return this.cartApi.unfreeze(cart.id, cart.version).pipe(
        tap(view => {
          if (!this.applyCommandCart(command, view)) return;
          if (attempt && view.status === 'ACTIVE' && view.id === attempt.cartId && view.version > attempt.version) {
            this.discardAttempt(command.scope);
          }
        }),
        catchError((error: unknown) => {
          if (!this.currentCommand(command)) return of(null);
          this.checkoutIssue.set(this.checkoutMessage(error, 'Chưa hủy được chốt. Kiểm tra trạng thái giỏ.'));
          return attempt ? this.inspectAttempt(command, attempt) : this.cartApi.get(cart.id).pipe(
            tap(view => this.applyCommandCart(command, view)), catchError(() => of(null)),
          );
        }),
      );
    });
  }

  submitCheckout(payments: readonly PosPayment[]): void {
    const cart = this.cart();
    const period = this.frozenRemaining();
    if (!cart?.preparationId || !cart.frozenOrderId || !isFrozenCart(cart) || !period || this.saleBlocked()) return;
    const checked = validatePosPayments(cart.totals?.payableTotal ?? -1, payments.map(payment => ({
      method: payment.method, amount: String(payment.amount), reference: payment.reference ?? '',
    })), cart.customerId);
    if ('error' in checked) { this.checkoutIssue.set(checked.error); return; }
    this.posAction(command => {
      if (!this.currentCommand(command)) return of(null);
      const items = Object.freeze(checked.payments.map(payment => Object.freeze({ ...payment })));
      const body = Object.freeze({ expectedVersion: cart.version, preparationId: cart.preparationId!, payments: items });
      const attempt = { cartId: cart.id, orderId: cart.frozenOrderId!, preparationId: body.preparationId, version: cart.version, body };
      if (!savePosAttempt(command.scope, attempt)) {
        this.checkoutIssue.set('Không lưu được tham chiếu phục hồi trong tab. Không gửi lệnh thanh toán.');
        return of(null);
      }
      this.pendingSale.set(attempt);
      return this.sendAttempt(command, attempt);
    });
  }

  replayCheckout(): void {
    const attempt = this.pendingSale();
    if (attempt?.body && !this.saleDone()) this.posAction(command => this.sendAttempt(command, attempt));
  }

  verifyCheckout(): void {
    const attempt = this.pendingSale();
    if (attempt) this.posAction(command => this.inspectAttempt(command, attempt));
  }

  private sendAttempt(command: ScopedCommand, attempt: PosPendingAttempt): Observable<unknown> {
    const paymentRequest = attempt.body;
    if (!paymentRequest || !this.currentCommand(command)) return of(null);
    this.checkoutIssue.set(null);
    return this.cartApi.checkout(attempt.cartId, paymentRequest).pipe(
      tap(result => {
        if (!this.currentCommand(command)) return;
        if (result.orderId !== attempt.orderId || result.cart.id !== attempt.cartId
          || result.cart.orderId !== attempt.orderId || result.cart.status !== 'CONSUMED'
          || !result.orderCode || !Array.isArray(result.payments) || !this.ownsCart(result.cart, command.scope)
          || result.payments.length !== paymentRequest.payments.length || result.payments.some((part, index) =>
            part?.method !== paymentRequest.payments[index]?.method
            || minorUnits(part.amount) !== minorUnits(paymentRequest.payments[index].amount))) {
          throw new Error('CHECKOUT_RESULT_MISMATCH');
        }
        this.completeSale(command.scope, { orderId: result.orderId, orderCode: result.orderCode, payments: result.payments });
      }),
      catchError((error: unknown) => {
        if (!this.currentCommand(command)) return of(null);
        this.checkoutIssue.set(this.checkoutMessage(error, 'Chưa rõ kết quả thanh toán. Không thu lại tiền.'));
        return this.inspectAttempt(command, attempt);
      }),
    );
  }

  private inspectAttempt(command: ScopedCommand, attempt: PosPendingAttempt): Observable<unknown> {
    return this.cartApi.get(attempt.cartId).pipe(
      switchMap(view => {
        if (!this.currentCommand(command) || view.id !== attempt.cartId || !this.ownsCart(view, command.scope)) return of(null);
        if (view.status === 'CONSUMED') {
          if (view.orderId !== attempt.orderId) {
            this.checkoutIssue.set('Đơn đã tạo không khớp tham chiếu. Liên hệ quản lý để đối chiếu; không thu lại tiền.');
            return of(null);
          }
          this.completeSale(command.scope, { orderId: attempt.orderId });
          return this.cartApi.confirmedOrderSummary(attempt.orderId).pipe(
            tap(summary => {
              if (!this.currentCommand(command) || this.saleDone()?.orderId !== attempt.orderId
                  || summary.orderId !== attempt.orderId || summary.storeId !== command.storeId
                  || summary.merchantId !== this.authorization.merchantId() || summary.status !== 'COMPLETED'
                  || !summary.orderCode) return;
              const parts = summary.payments;
              const valid = Array.isArray(parts) && parts.length <= 2
                && new Set(parts.map(part => part.method)).size === parts.length && parts.every(
                  part => Object.hasOwn(PAYMENT_LABEL, part.method) && (minorUnits(part.amount) ?? 0n) > 0n,
                ) && parts.reduce((total, part) => total + (minorUnits(part.amount) ?? 0n), 0n)
                  === minorUnits(summary.totalAmount);
              this.saleDone.set({
                orderId: attempt.orderId, orderCode: summary.orderCode,
                ...(valid ? { payments: parts.map(part => ({
                  method: part.method as PosPaymentMethod, amount: Number(part.amount),
                })) } : {}),
              });
            }),
            catchError(() => of(null)),
          );
        }
        this.applyCommandCart(command, view);
        if (view.version > attempt.version && (
          view.status === 'ACTIVE' || view.status === 'CANCELLED' ||
          (view.status === 'FROZEN' && view.preparationId !== attempt.preparationId)
        )) {
          this.discardAttempt(command.scope);
          this.checkoutIssue.set('Máy chủ xác nhận lần chốt cũ không còn hiệu lực. Kiểm tra giỏ trước khi bán tiếp.');
        }
        return of(null);
      }),
      catchError(() => {
        if (this.currentCommand(command)) this.checkoutIssue.set('Chưa đọc được trạng thái giỏ này. Không thu lại tiền.');
        return of(null);
      }),
    );
  }

  private discardAttempt(scope: string): void {
    clearPosAttempt(scope);
    this.pendingSale.set(null);
  }

  private completeSale(scope: string, sale: PosCompletedSale): void {
    this.discardAttempt(scope);
    this.checkoutIssue.set(null);
    this.saleDone.set(sale);
    this.applyCart(null);
    this.customerName.set(null);
    this.forgetCustomer();
  }

  startNewSale(): void {
    if (!this.saleDone() || this.cartBusy() || this.pendingSale()) return;
    this.saleDone.set(null);
    this.refresh.update(value => value + 1);
    this.focusScanInput();
  }

  private applyCommandCart(command: ScopedCommand, cart: PosCartView): boolean {
    if (!this.currentCommand(command) || !this.ownsCart(cart, command.scope)) return false;
    const previously = this.cart();
    if (previously?.id === cart.id && previously.version > cart.version) return false;
    this.applyCart(cart);
    return true;
  }

  private reloadSameScope(storeId: string, scope: string): void {
    const epoch = this.queueEpoch;
    this.cartApi.current(storeId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: ({ cart }) => {
        if (epoch !== this.queueEpoch || scope !== this.actorScope() || this.pendingSale() || this.saleDone()) return;
        const previous = this.cart();
        if (cart && this.ownsCart(cart, scope) && (!previous || (
          cart.id === previous.id && cart.version >= previous.version
        ))) this.applyCart(cart);
        else if (!cart && !previous) this.applyCart(null);
      }, error: () => undefined,
    });
  }

  private requireCart(): PosCartView {
    const cart = this.cart();
    if (!cart) {
      throw new Error('Chưa có giỏ hàng tại Điểm này.');
    }
    return cart;
  }

  private handleCommandError(command: ScopedCommand, error: unknown): void {
    const taxCode = taxBlockedCode(error);
    if (taxCode) {
      // Chặn vì thuế: hiện banner + hướng dẫn cấu hình, giữ
      // Spotlight khi quét, xả lệnh xếp sau để không bắn nhiều
      // toast thuế, nhưng không nạp lại giỏ (giỏ không đổi).
      this.taxBlocked.set({
        code: taxCode,
        message: mapPosError(error, 'Chưa bán được do cấu hình thuế.'),
      });
      this.taxConfigError.set(null);
      this.queueEpoch++;
      return;
    }
    if (
      command.kind === 'scan' &&
      !(error as { fromCartAdd?: boolean } | null)?.fromCartAdd
    ) {
      // Lỗi quét chỉ hiện ở toast chữ rõ ràng, xóa Spotlight cũ.
      this.closeScanResult();
    }
    const httpStatus = (error as { status?: unknown } | null)?.status;
    if (httpStatus === 409) {
      // Lệch phiên bản/trạng thái: xả lệnh xếp sau, nạp giỏ mới nhất.
      this.queueEpoch++;
      const storeId = this.storeId();
      if (storeId && this.canOperate()) {
        this.reloadSameScope(storeId, this.actorScope());
      }
    }
  }

  /**
   * Từ POS (ngữ cảnh Điểm) sang trang cấu hình thuế (ngữ cảnh
   * Chuỗi): kích hoạt workspace Chuỗi trước rồi mới điều hướng,
   * không navigate thẳng khi đang ở Điểm.
   */
  openTaxConfiguration(): void {
    if (!this.canConfigureTax() || this.taxConfigBusy()) {
      return;
    }
    const merchantId =
      this.storeContext.merchantId() ?? this.authorization.merchantId();
    if (!merchantId) {
      this.taxConfigError.set(
        'Chưa xác định được Chuỗi Kinh Doanh của Điểm này. Tải lại trang rồi thử lại.',
      );
      return;
    }
    this.taxConfigBusy.set(true);
    this.taxConfigError.set(null);
    this.authorization
      .activateWorkspace(merchantId)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.taxConfigBusy.set(false)),
      )
      .subscribe({
        next: (snapshot) => {
          if (!snapshot) {
            this.taxConfigError.set(
              'Chưa chuyển được sang ngữ cảnh Chuỗi Kinh Doanh. Thử lại sau ít phút.',
            );
            return;
          }
          void this.router.navigateByUrl('/dashboard/tax-profiles');
        },
        error: (error: unknown) =>
          this.taxConfigError.set(
            mapPosError(
              error,
              'Chưa chuyển được sang ngữ cảnh Chuỗi Kinh Doanh. Thử lại sau ít phút.',
            ),
          ),
      });
  }

  private applyCart(cart: PosCartView | null): void {
    this.cart.set(cart);
    this.setFrozenRemaining(
      cart && isFrozenCart(cart) ? cart.remainingSeconds : null,
    );
  }

  /** Đếm ngược từ remainingSeconds server trả, không so đồng hồ máy. */
  private setFrozenRemaining(remaining: number | null): void {
    this.clearFrozenTimer();
    this.frozenRemaining.set(remaining);
    if (remaining === null) {
      return;
    }
    this.frozenTimer = setInterval(() => {
      const current = this.frozenRemaining();
      if (current === null || current <= 1) {
        this.clearFrozenTimer();
        this.frozenRemaining.set(0);
        const storeId = this.storeId();
        if (storeId && this.canOperate()) {
          this.reloadSameScope(storeId, this.actorScope());
        }
        return;
      }
      this.frozenRemaining.set(current - 1);
    }, 1000);
  }

  private clearFrozenTimer(): void {
    if (this.frozenTimer !== null) {
      clearInterval(this.frozenTimer);
      this.frozenTimer = null;
    }
  }

  /** Đóng Spotlight ngay; không xóa lựa chọn sản phẩm trên lưới. */
  closeScanResult(): void {
    this.clearSpotlightTimer();
    this.scanResult.set(null);
  }

  private restartSpotlightTimer(): void {
    this.clearSpotlightTimer();
    this.spotlightKey.update((value) => value + 1);
    this.spotlightTimer = setTimeout(
      () => this.closeScanResult(),
      SPOTLIGHT_LIFE_MS,
    );
  }

  private clearSpotlightTimer(): void {
    if (this.spotlightTimer !== null) {
      clearTimeout(this.spotlightTimer);
      this.spotlightTimer = null;
    }
  }

  onSearchInput(value: string): void {
    this.searchInput.set(value);
    this.searchInput$.next(value);
  }

  onSearchEnter(): void {
    this.page.set(0);
    this.keyword.set(this.searchInput().trim());
  }

  onCategoryChange(categoryId: string | null): void {
    this.page.set(0);
    this.categoryId.set(categoryId);
  }

  onPageChange(page: number): void {
    if (page >= 0 && page < this.totalPages()) {
      this.page.set(page);
    }
  }

  retry(): void {
    this.refresh.update((value) => value + 1);
  }

  /** Bấm sản phẩm chỉ chọn/mở rộng xem đơn vị. */
  onSelectProduct(item: PosCatalogItem): void {
    this.selectedProductId.set(item.productId);
    this.expandedProductId.update((current) =>
      current === item.productId ? null : item.productId,
    );
  }

  /** Bấm vào đơn vị: thêm đúng sản phẩm + đơn vị đó vào giỏ. */
  onUnitSelect(event: { item: PosCatalogItem; unit: PosUnitOption }): void {
    const storeId = this.storeId();
    if (
      !storeId ||
      !this.canOperate() ||
      this.cancelPending ||
      this.checkoutWorking() ||
      this.saleBlocked() ||
      this.cartFrozen() ||
      !event.unit.priceConfigured
    ) {
      return;
    }
    this.cartNotice.set(null);
    this.enqueue({
      kind: 'add',
      storeId,
      productId: event.item.productId,
      unitCode: event.unit.unitCode,
      requestKey: newRequestKey(),
      epoch: this.queueEpoch,
    });
  }

  onCartQuantityChange(change: PosCartQuantityChange): void {
    const storeId = this.storeId();
    if (!storeId || this.cancelPending || this.checkoutWorking() || this.saleBlocked() || this.cartFrozen()) {
      return;
    }
    this.enqueue({
      kind: 'quantity',
      storeId,
      lineId: change.line.id,
      quantity: change.quantity,
      unitCode: change.unitCode,
      epoch: this.queueEpoch,
    });
  }

  onCartRemoveLine(line: PosCartLine): void {
    const storeId = this.storeId();
    if (!storeId || this.cancelPending || this.checkoutWorking() || this.saleBlocked() || this.cartFrozen()) {
      return;
    }
    this.enqueue({
      kind: 'remove',
      storeId,
      lineId: line.id,
      epoch: this.queueEpoch,
    });
  }

  /**
   * Hủy giỏ: tăng queueEpoch xả lệnh đang chờ, khóa bấm đúp bằng
   * cancelPending tới khi lệnh hủy chạy xong trong hàng đợi.
   */
  onCartCancel(): void {
    const storeId = this.storeId();
    if (!storeId || this.cancelPending || this.checkoutWorking() || this.saleBlocked() || this.cartFrozen() || !this.cart()) {
      return;
    }
    this.cancelPending = true;
    this.queueEpoch++;
    this.enqueue({ kind: 'cancel', storeId, epoch: this.queueEpoch });
  }

  highlightedUnitFor(item: PosCatalogItem): string | null {
    const result = this.scanResult();
    return result && result.item.productId === item.productId
      ? result.scannedUnitCode
      : null;
  }

  /**
   * Máy quét dạng bàn phím + Enter: xóa trắng ô quét ngay lập tức
   * trước khi gửi request để lần bắn kế tiếp không nối dính hai mã.
   */
  onScanEnter(input: HTMLInputElement): void {
    const code = input.value.trim();
    input.value = '';
    const storeId = this.storeId();
    if (!code || !storeId || this.checkoutWorking() || this.saleBlocked() || !this.canOperate()) {
      return;
    }
    this.enqueue({ kind: 'scan', storeId, code, epoch: this.queueEpoch });
  }

  @HostListener('document:keydown', ['$event'])
  onDocumentKeydown(event: KeyboardEvent): void {
    if (event.key !== 'F2') {
      return;
    }
    // Không cướp focus khi đang mở dialog.
    if (document.querySelector('.p-dialog, [role="dialog"]')) {
      return;
    }
    event.preventDefault();
    this.focusScanInput();
  }

  focusScanInput(): void {
    this.scanInput?.nativeElement.focus();
  }

  scanPriceLabel(): string {
    const unit = this.scannedUnit();
    if (!unit || !unit.priceConfigured || unit.effectivePrice === null) {
      return 'Chưa cấu hình giá';
    }
    return formatPosPrice(unit.effectivePrice, unit.currencyCode);
  }

  scanStockLabel(): string {
    const result = this.scanResult();
    const unit = this.scannedUnit();
    if (!result || !unit) {
      return '';
    }
    if (isServiceItem(result.item) || unit.stockStatus === 'UNTRACKED') {
      return result.item.productKind === 'SERVICE'
        ? 'Dịch vụ'
        : 'Không theo dõi tồn';
    }
    if (unit.stockStatus === 'OUT_OF_STOCK' || (unit.sellableQuantity ?? 0) <= 0) {
      return 'Hết tồn';
    }
    return `Tồn ${formatPosQuantity(unit.sellableQuantity)} ${unitLabel(unit)}`;
  }

  scanUnitLabel(): string {
    const unit = this.scannedUnit();
    return unit ? unitLabel(unit) : (this.scanResult()?.scannedUnitCode ?? '');
  }

  sellableReasonLabel(): string {
    return sellableReasonMessage(this.scanResult()?.sellableReason ?? null);
  }
}
