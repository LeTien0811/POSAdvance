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
  Subject,
  catchError,
  debounceTime,
  distinctUntilChanged,
  finalize,
  of,
  switchMap,
} from 'rxjs';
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
import { mapPosError, sellableReasonMessage } from './pos-error-mapper';
import {
  PosProductCardComponent,
  formatPosPrice,
  formatPosQuantity,
  unitLabel,
} from './components/pos-product-card.component';

const PAGE_SIZE = 24;
/** Spotlight tự ẩn sau 6 giây; quét mới tính lại hẹn giờ. */
const SPOTLIGHT_LIFE_MS = 6000;

/**
 * Màn bán hàng mới bước đầu (6B-1a, chỉ đọc): lưới sản phẩm trái,
 * khung giỏ phải chờ nối ở 6B-1b. Màn cũ /dashboard/orders/create
 * giữ nguyên. Đọc dùng switchMap: đổi Điểm/tìm/lọc/trang hủy request
 * cũ, không hiện dữ liệu Điểm cũ. Frontend không tự tính giá/tồn.
 */
@Component({
  selector: 'app-pos',
  standalone: true,
  imports: [PosProductCardComponent],
  templateUrl: './pos.page.html',
  styleUrl: './pos.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class PosPage {
  private readonly api = inject(PosCatalogApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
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
  private scanSeq = 0;
  private spotlightTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly searchInput$ = new Subject<string>();
  private readonly scan$ = new Subject<{ storeId: string; code: string }>();
  private previousStoreId: string | null | undefined = undefined;

  constructor() {
    this.destroyRef.onDestroy(() => this.clearSpotlightTimer());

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

    this.scan$
      .pipe(
        switchMap(({ storeId, code }) => {
          const seq = ++this.scanSeq;
          this.scanning.set(true);
          return this.api.scan(storeId, code).pipe(
            catchError(() => {
              // Lỗi quét chỉ hiện ở toast chữ rõ ràng (interceptor
              // chuẩn hóa), không hiện dòng lỗi inline dưới ô quét.
              this.closeScanResult();
              return of(null);
            }),
            finalize(() => {
              if (seq === this.scanSeq) {
                this.scanning.set(false);
              }
            }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((result) => {
        if (result) {
          this.scanResult.set(result);
          this.selectedProductId.set(result.item.productId);
          this.restartSpotlightTimer();
        }
        this.focusScanInput();
      });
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

  /** Bấm sản phẩm chỉ chọn/mở rộng xem đơn vị, chưa thêm giỏ. */
  onSelectProduct(item: PosCatalogItem): void {
    this.selectedProductId.set(item.productId);
    this.expandedProductId.update((current) =>
      current === item.productId ? null : item.productId,
    );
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
    this.scan$.next({ storeId, code });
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
