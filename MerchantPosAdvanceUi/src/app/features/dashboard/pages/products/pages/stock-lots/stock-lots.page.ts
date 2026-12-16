import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { TableModule } from 'primeng/table';
import { finalize, firstValueFrom } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { LotAllocationPreviewResult, StockLotItem } from '../../../../../../shared/interfaces/inventory-management.interface';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';

/**
 * Tra cứu lô + phân bổ thủ công theo thứ tự ưu tiên xuất lô. API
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
  // Phân bổ thủ công: thứ tự lô được xuất trước (StoreLotPriority phía server).
  readonly manualOrder = signal<string[]>([]);
  private savedOrder: string[] = [];
  readonly savingOrder = signal(false);
  readonly orderMessage = signal<string | null>(null);
  readonly preview = signal<LotAllocationPreviewResult | null>(null);
  readonly previewing = signal(false);
  requestedQty: number | null = null;
  policy: 'FEFO' | 'FIFO' = 'FEFO';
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
      this.selectedProduct.set(null); this.lots.set([]); this.products.set([]); this.resetManual();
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
    this.lots.set([]); this.resetManual();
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
          this.loadPriorities(storeId, product.productId, seq);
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

  private resetManual(): void {
    this.manualOrder.set([]); this.savedOrder = [];
    this.orderMessage.set(null); this.preview.set(null);
    this.requestedQty = null;
  }

  /** Lô được phép đưa vào thứ tự thủ công: đang dùng, chưa hết hạn, còn khả dụng. */
  eligibleLots(): StockLotItem[] {
    return this.lots().filter(l => l.status === 'ACTIVE'
      && this.expiryState(l) !== 'expired' && (this.availableQty(l) ?? 0) > 0);
  }
  orderedLots(): StockLotItem[] {
    const byId = new Map(this.eligibleLots().map(l => [l.lotId, l]));
    return this.manualOrder().map(id => byId.get(id)).filter((l): l is StockLotItem => !!l);
  }
  unorderedLots(): StockLotItem[] {
    const inOrder = new Set(this.manualOrder());
    return this.eligibleLots().filter(l => !inOrder.has(l.lotId));
  }
  orderDirty(): boolean {
    return JSON.stringify(this.manualOrder()) !== JSON.stringify(this.savedOrder);
  }

  private loadPriorities(storeId: string, productId: string, seq: number): void {
    this.api.getLotPriorities(storeId, productId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: items => {
          if (seq !== this.requestSeq) return;
          const eligible = new Set(this.eligibleLots().map(l => l.lotId));
          const order = [...(items ?? [])]
            .sort((a, b) => a.priorityRank - b.priorityRank)
            .map(i => i.lotId).filter(id => eligible.has(id));
          this.manualOrder.set(order); this.savedOrder = [...order];
        },
        error: () => {
          if (seq !== this.requestSeq) return;
          this.orderMessage.set('Không tải được thứ tự ưu tiên đã lưu; chưa nên lưu đè khi chưa rõ trạng thái hiện tại.');
        },
      });
  }

  includeLot(lotId: string): void {
    if (!this.manualOrder().includes(lotId)) this.manualOrder.update(o => [...o, lotId]);
    this.preview.set(null);
  }
  excludeLot(lotId: string): void {
    this.manualOrder.update(o => o.filter(id => id !== lotId));
    this.preview.set(null);
  }
  moveLot(lotId: string, dir: -1 | 1): void {
    const order = [...this.manualOrder()];
    const i = order.indexOf(lotId); const j = i + dir;
    if (i < 0 || j < 0 || j >= order.length) return;
    [order[i], order[j]] = [order[j], order[i]];
    this.manualOrder.set(order); this.preview.set(null);
  }

  /**
   * Lưu thứ tự thủ công: rank 1..n cho lô trong danh sách, gỡ (isActive=false)
   * lô đã lưu trước đây nhưng bị loại. Gửi tuần tự; lỗi giữa chừng thì báo rõ
   * và tải lại trạng thái server thay vì giả định đã lưu xong.
   */
  async saveOrder(): Promise<void> {
    const storeId = this.storeContext.currentStoreId();
    const product = this.selectedProduct();
    if (!storeId || !product || !this.canView() || this.savingOrder()) return;
    const order = this.manualOrder();
    const removed = this.savedOrder.filter(id => !order.includes(id));
    this.savingOrder.set(true); this.orderMessage.set(null);
    try {
      for (let i = 0; i < order.length; i++) {
        await firstValueFrom(this.api.setLotPriority({
          storeId, merchantProductId: product.productId, lotId: order[i],
          priorityRank: i + 1, isActive: true, reason: 'Phân bổ thủ công từ màn hình Lô Hàng',
        }));
      }
      for (const lotId of removed) {
        await firstValueFrom(this.api.setLotPriority({
          storeId, merchantProductId: product.productId, lotId,
          priorityRank: 9999, isActive: false, reason: 'Gỡ khỏi thứ tự thủ công',
        }));
      }
      this.savedOrder = [...order];
      this.orderMessage.set(order.length
        ? 'Đã lưu thứ tự xuất lô thủ công. Lô ngoài danh sách vẫn xuất theo FEFO/FIFO sau các lô ưu tiên.'
        : 'Đã gỡ toàn bộ thứ tự thủ công; xuất lô trở lại FEFO/FIFO mặc định.');
    } catch {
      this.orderMessage.set('Lưu thứ tự chưa hoàn tất (có thể đã lưu một phần). Đang tải lại trạng thái từ server để đối chiếu.');
      this.loadPriorities(storeId, product.productId, this.requestSeq);
    } finally { this.savingOrder.set(false); }
  }

  /** Mô phỏng phân bổ với thứ tự ĐÃ LƯU + policy; không trừ kho, không tạo đơn. */
  runPreview(): void {
    const storeId = this.storeContext.currentStoreId();
    const product = this.selectedProduct();
    if (!storeId || !product || !this.canView() || this.previewing()) return;
    if (!this.requestedQty || this.requestedQty <= 0) {
      this.orderMessage.set('Nhập số lượng cần phân bổ lớn hơn 0 để mô phỏng.'); return;
    }
    if (this.orderDirty()) {
      this.orderMessage.set('Thứ tự đang sửa chưa lưu — mô phỏng dùng thứ tự đã lưu trên server. Hãy lưu trước nếu muốn mô phỏng thứ tự mới.');
    }
    const seq = this.requestSeq;
    this.previewing.set(true);
    this.api.previewLotAllocation({ storeId, merchantProductId: product.productId,
        requestedQty: this.requestedQty, policy: this.policy })
      .pipe(finalize(() => this.previewing.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: res => { if (seq === this.requestSeq) this.preview.set(res); },
        error: () => { if (seq === this.requestSeq) this.orderMessage.set('Không mô phỏng được phân bổ lô. Kiểm tra quyền và số lượng rồi thử lại.'); },
      });
  }

  statusLabel(status?: string): string {
    if (!status) return '—';
    return { ACTIVE: 'Đang dùng', DEPLETED: 'Đã hết', EXPIRED: 'Hết hạn',
      QUARANTINE: 'Cách ly', CANCELLED: 'Đã hủy' }[status] ?? status;
  }
}
