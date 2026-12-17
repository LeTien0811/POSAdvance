import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StockTakeResponse } from '../../../../../../shared/interfaces/inventory-management.interface';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';

/**
 * Phiếu kiểm kê kho: nhập số lượng thực tế đếm được, server tính chênh lệch
 * so với tồn hệ thống và chỉ điều chỉnh tồn khi ghi sổ (post). Dùng client
 * batch2D khớp StockTakeController; quyền STOCKTAKE_MANAGEMENT do server
 * chặn, UI gate chỉ để ẩn thao tác. Cửa hàng lấy từ StoreContext.
 */
@Component({
  selector: 'app-stock-take', standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, TableModule],
  templateUrl: './stock-take.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockTakePage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly canManage = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.STOCK.STOCKTAKE_MANAGEMENT));

  readonly rows = signal<StockTakeResponse[]>([]);
  readonly totalRecords = signal(0);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly actionId = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  private page = 0; private size = 15;

  adjustmentNo = 'KK-' + crypto.randomUUID();
  notes = '';
  keyword = '';
  readonly products = signal<StoreProductManagementItem[]>([]);
  productId = ''; actualQuantity: number | null = null; reason = '';
  readonly items = signal<{ merchantProductId: string; name: string; actualQuantity: number; reason?: string }[]>([]);

  constructor() { queueMicrotask(() => { this.load(); this.search(); }); }

  load(): void {
    this.error.set(null); this.loading.set(true);
    this.api.getStockTakes({ storeId: this.storeContext.currentStoreId() ?? undefined, page: this.page, size: this.size })
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res: any) => {
          const content = Array.isArray(res) ? res : (res?.content ?? []);
          this.rows.set(content);
          this.totalRecords.set(Number(res?.totalElements ?? content.length) || 0);
        },
        error: () => { this.rows.set([]); this.error.set('Không tải được danh sách phiếu kiểm kê. Kiểm tra quyền STOCKTAKE_MANAGEMENT và cửa hàng đang chọn; không suy diễn là chưa có phiếu nào.'); },
      });
  }
  onLazyLoad(event: TableLazyLoadEvent): void {
    this.page = Math.floor((event.first ?? 0) / (event.rows ?? 15));
    this.size = event.rows ?? 15; this.load();
  }
  search(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!storeId) return;
    this.api.getReceiptProducts(storeId, this.keyword.trim())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: items => this.products.set(items ?? []),
        error: () => this.error.set('Không tải được sản phẩm của cửa hàng đang chọn.') });
  }
  addItem(): void {
    const product = this.products().find(p => p.productId === this.productId);
    // Số lượng thực tế có thể bằng 0 (hết hàng khi đếm) nhưng không được âm.
    if (!product || this.actualQuantity == null || this.actualQuantity < 0) {
      this.error.set('Chọn sản phẩm và nhập số lượng thực tế không âm.'); return;
    }
    if (this.items().some(i => i.merchantProductId === product.productId)) {
      this.error.set('Sản phẩm đã có trong phiếu; xóa dòng rồi thêm lại nếu đếm lại.'); return;
    }
    this.items.update(list => [...list, { merchantProductId: product.productId, name: product.name,
      actualQuantity: this.actualQuantity!, reason: this.reason.trim() || undefined }]);
    this.productId = ''; this.actualQuantity = null; this.reason = ''; this.error.set(null);
  }
  removeItem(index: number): void { this.items.update(list => list.filter((_, i) => i !== index)); }

  create(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!this.canManage() || this.saving() || !storeId || !this.items().length) return;
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.createStockTake({ storeId, adjustmentNo: this.adjustmentNo,
      notes: this.notes.trim() || undefined,
      items: this.items().map(({ merchantProductId, actualQuantity, reason }) => ({ merchantProductId, actualQuantity, reason })) })
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => { this.notice.set(`Đã tạo phiếu kiểm kê ${r.adjustmentNo} ở trạng thái ${r.status}. Ghi sổ để điều chỉnh tồn theo số đếm thực tế.`);
          this.items.set([]); this.notes = ''; this.adjustmentNo = 'KK-' + crypto.randomUUID(); this.load(); },
        error: () => this.error.set('Chưa xác định kết quả tạo phiếu. Tải lại danh sách kiểm tra số phiếu trước khi tạo lại để tránh trùng.'),
      });
  }
  changeDraft(row: StockTakeResponse, action: 'post' | 'cancel'): void {
    if (!this.canManage() || row.status !== 'DRAFT' || this.actionId()) return;
    const label = action === 'post' ? 'ghi sổ (điều chỉnh tồn theo kiểm kê)' : 'hủy';
    if (!window.confirm(`Bạn có chắc muốn ${label} phiếu kiểm kê ${row.adjustmentNo}?`)) return;
    this.actionId.set(row.id); this.error.set(null);
    const req = action === 'post' ? this.api.postStockTake(row.id) : this.api.cancelStockTake(row.id);
    req.pipe(finalize(() => this.actionId.set(null)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: () => this.load(),
        error: () => this.error.set('Không cập nhật được phiếu. Tải lại trạng thái trước khi thử lại.') });
  }
  statusLabel(status: string): string {
    return { DRAFT: 'Nháp', POSTED: 'Đã ghi sổ', CANCELLED: 'Đã hủy' }[status] ?? status;
  }
}
