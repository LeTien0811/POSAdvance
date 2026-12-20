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
import { mapPosError, sellableReasonMessage, taxBlockedCode } from './pos-error-mapper';
import { PosCartApi, newRequestKey } from './pos-cart.api';
import {
  PosCartLine,
  PosCartView,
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
  | { kind: 'cancel'; storeId: string; epoch: number };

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
  imports: [PosProductCardComponent, PosCartComponent],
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
  private readonly command$ = new Subject<CartCommand>();
  private previousStoreId: string | null | undefined = undefined;

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.clearSpotlightTimer();
      this.clearFrozenTimer();
    });

    // Đổi Điểm: reset đồng bộ bộ lọc/kết quả quét trước khi gọi lại API,
    // không giữ danh mục hay sản phẩm của Điểm cũ.
    effect(() => {
      const storeId = this.storeId();
      if (this.previousStoreId !== undefined && this.previousStoreId !== storeId) {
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
          this.taxBlocked.set(null);
          this.taxConfigError.set(null);
          this.setFrozenRemaining(null);
          this.items.set([]);
          this.categories.set([]);
          this.totalElements.set(0);
        });
      }
      this.previousStoreId = storeId;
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
      storeId: this.storeId(),
      canOperate: this.canOperate(),
      ready: this.contextReady(),
    }));
    toObservable(cartRequest)
      .pipe(
        switchMap(({ storeId, canOperate, ready }) => {
          if (!ready || !storeId || !canOperate) {
            this.cart.set(null);
            this.cartLoading.set(false);
            return of(null);
          }
          this.cartLoading.set(true);
          return this.cartApi.current(storeId).pipe(
            map((result) => result.cart),
            catchError(() => of(null)),
            finalize(() => this.cartLoading.set(false)),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((cart) => {
        // Chỉ nhận giỏ của Điểm đang chọn; không ghi đè giỏ vừa tạo
        // thêm món trong lúc lời gọi nạp giỏ ban đầu chưa về.
        const current = this.cart();
        if (
          (!cart && !current) ||
          (cart &&
            cart.storeId === this.storeId() &&
            (!current || current.id === cart.id))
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
    this.pendingCommands++;
    this.cartBusy.set(true);
    this.command$.next(command);
  }

  private executeCommand(command: CartCommand): Observable<unknown> {
    // Lệnh xếp hàng trước điểm lỗi 409/hủy giỏ/đổi Điểm bị xả bỏ.
    if (command.epoch !== this.queueEpoch || command.storeId !== this.storeId()) {
      this.pendingCommands = Math.max(0, this.pendingCommands - 1);
      this.cartBusy.set(this.pendingCommands > 0);
      return of(null);
    }
    if (command.kind === 'scan') {
      this.scanning.set(true);
    }
    return defer(() => this.runCommand(command)).pipe(
      catchError((error: unknown) => {
        this.handleCommandError(command, error);
        return of(null);
      }),
      finalize(() => {
        this.pendingCommands = Math.max(0, this.pendingCommands - 1);
        this.cartBusy.set(this.pendingCommands > 0);
        this.scanning.set(false);
        if (command.kind === 'cancel') {
          this.cancelPending = false;
        }
        if (command.kind === 'scan' || command.kind === 'add') {
          this.focusScanInput();
        }
      }),
    );
  }

  private runCommand(command: CartCommand): Observable<unknown> {
    switch (command.kind) {
      case 'scan':
        return this.api.scan(command.storeId, command.code).pipe(
          switchMap((result) => {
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
              command.storeId,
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
          command.storeId,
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
          .pipe(tap((view: PosCartView) => this.applyCart(view)));
      }
      case 'remove': {
        const cart = this.requireCart();
        return this.cartApi
          .remove(cart.id, command.lineId, cart.version)
          .pipe(tap((view: PosCartView) => this.applyCart(view)));
      }
      case 'cancel': {
        const cart = this.cart();
        if (!cart) {
          return of(null);
        }
        return this.cartApi
          .cancel(cart.id, cart.version)
          .pipe(tap(() => this.applyCart(null)));
      }
    }
  }

  /**
   * Thêm một đơn vị vào giỏ. Chưa có giỏ thì tạo trước và lưu ngay
   * vào state, để thêm món lỗi cũng không đẻ giỏ rác ở lần bấm sau.
   */
  private addToCart(
    storeId: string,
    productId: string,
    unitCode: string,
    requestKey: string,
  ): Observable<PosCartView> {
    const existing = this.cart();
    const cart$ =
      existing && existing.storeId === storeId && isEditableCart(existing)
        ? of(existing)
        : this.cartApi
            .create(storeId, newRequestKey())
            .pipe(tap((view) => this.applyCart(view)));
    return cart$.pipe(
      switchMap((cart) =>
        this.cartApi.add(cart.id, {
          expectedVersion: cart.version,
          requestKey,
          productId,
          quantity: 1,
          unitCode,
        }),
      ),
      tap((view) => {
        this.taxBlocked.set(null);
        this.applyCart(view);
      }),
    );
  }

  private requireCart(): PosCartView {
    const cart = this.cart();
    if (!cart) {
      throw new Error('Chưa có giỏ hàng tại Điểm này.');
    }
    return cart;
  }

  private handleCommandError(command: CartCommand, error: unknown): void {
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
        this.cartApi.current(storeId).subscribe({
          next: (result) => this.applyCart(result.cart),
          error: () => undefined,
        });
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
          this.cartApi.current(storeId).subscribe({
            next: (result) => this.applyCart(result.cart),
            error: () => undefined,
          });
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
    if (!storeId || this.cancelPending || this.cartFrozen()) {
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
    if (!storeId || this.cancelPending || this.cartFrozen()) {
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
    if (!storeId || this.cancelPending || this.cartFrozen() || !this.cart()) {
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
    if (!code || !storeId || !this.canOperate()) {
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
