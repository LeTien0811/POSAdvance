import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StockLotItem } from '../../../../../../shared/interfaces/inventory-management.interface';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';

/**
 * Tra cứu lô hàng theo cửa hàng + sản phẩm (chỉ đọc). API
 * GET /api/v1/inventory/lots bắt buộc cả storeId và merchantProductId,
 * quyền INVENTORY_LOT_MANAGEMENT do server chặn; UI gate chỉ ẩn nội dung.
 * Cửa hàng lấy từ StoreContext, không nhận tenant từ client. Đổi cửa hàng
 * thì xóa sản phẩm/lô đang xem để không hiện dữ liệu của ngữ cảnh cũ.
 */
@Component({
  selector: 'app-stock-lots', standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, TableModule],
  templateUrl: './stock-lots.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockLotsPage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly canView = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.INVENTORY.LOT_MANAGEMENT));

  readonly lots = signal<StockLotItem[]>([]);
  readonly products = signal<StoreProductManagementItem[]>([]);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly selectedProduct = signal<StoreProductManagementItem | null>(null);
  keyword = '';
  productId = '';
  // Chống response cũ ghi đè khi đổi cửa hàng/sản phẩm liên tiếp.
  private requestSeq = 0;
  private lastStoreId: string | null | undefined = undefined;
  private authSearchDone = false;

  constructor() {
    effect(() => {
      const storeId = this.storeContext.currentStoreId();
      if (this.lastStoreId === undefined) { this.lastStoreId = storeId; return; }
      if (storeId === this.lastStoreId) return;
      this.lastStoreId = storeId;
      this.requestSeq++;
      this.productId = ''; this.keyword = '';
      this.selectedProduct.set(null); this.lots.set([]); this.products.set([]);
      this.error.set(null); this.loading.set(false); this.authSearchDone = false;
      queueMicrotask(() => this.search());
    });
    // Auth có thể chưa ready lúc constructor chạy; khi quyền sẵn sàng thì nạp sản phẩm.
    effect(() => { if (this.canView() && !this.authSearchDone) { this.authSearchDone = true; queueMicrotask(() => this.search()); } });
  }

  search(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!storeId || !this.canView()) { this.products.set([]); return; }
    const seq = ++this.requestSeq;
    this.api.getReceiptProducts(storeId, this.keyword.trim())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: items => { if (seq === this.requestSeq) this.products.set(items ?? []); },
        error: () => { if (seq === this.requestSeq) this.error.set('Không tải được sản phẩm của cửa hàng đang chọn.'); },
      });
  }

  loadLots(): void {
    const storeId = this.storeContext.currentStoreId();
    const product = this.products().find(p => p.productId === this.productId) ?? null;
    this.selectedProduct.set(product);
    this.lots.set([]);
    if (!storeId || !product || !this.canView()) return;
    const seq = ++this.requestSeq;
    this.error.set(null); this.loading.set(true);
    this.api.getStockLots(storeId, product.productId)
      .pipe(finalize(() => { if (seq === this.requestSeq) this.loading.set(false); }),
        takeUntilDestroyed(this.destroyRef))
      .subscribe({
        // Sắp xếp FEFO để xem: hạn gần nhất trước, lô không hạn xuống cuối.
        next: items => {
          if (seq !== this.requestSeq) return;
          this.lots.set([...(items ?? [])].sort((a, b) =>
            (a.expiryAt ?? '9999').localeCompare(b.expiryAt ?? '9999')));
        },
        error: () => {
          if (seq !== this.requestSeq) return;
          this.lots.set([]);
          this.error.set('Không tải được lô hàng. Kiểm tra quyền INVENTORY_LOT_MANAGEMENT và cửa hàng đang chọn; không suy diễn là sản phẩm chưa có lô nào.');
        },
      });
  }

  /** Tồn khả dụng của lô = tồn thực tế − đã giữ chỗ; thiếu dữ liệu thì không suy diễn. */
  availableQty(lot: StockLotItem): number | null {
    if (lot.onHandQty == null || lot.reservedQty == null) return null;
    return lot.onHandQty - lot.reservedQty;
  }
  expiryState(lot: StockLotItem): 'expired' | 'near' | 'ok' | 'none' {
    if (!lot.expiryAt) return 'none';
    const days = (new Date(lot.expiryAt).getTime() - Date.now()) / 86_400_000;
    if (Number.isNaN(days)) return 'none';
    return days < 0 ? 'expired' : days <= 30 ? 'near' : 'ok';
  }
  statusLabel(status?: string): string {
    if (!status) return '—';
    return { ACTIVE: 'Đang dùng', DEPLETED: 'Đã hết', EXPIRED: 'Hết hạn',
      QUARANTINE: 'Cách ly', CANCELLED: 'Đã hủy' }[status] ?? status;
  }
}
