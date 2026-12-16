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
import { StockIssueResponse, StockIssueType } from '../../../../../../shared/interfaces/inventory-management.interface';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';

/**
 * Phiếu xuất kho (hư hỏng / sử dụng nội bộ / trả nhà cung cấp / khác).
 * Dùng client batch2D khớp StockIssueController; quyền STOCK_ISSUE_MANAGEMENT
 * do server chặn, UI gate chỉ để ẩn thao tác. Cửa hàng lấy từ StoreContext
 * (WorkingContext), không cho chọn tenant tùy ý. Phiếu tạo ở DRAFT, chỉ trừ
 * tồn khi ghi sổ (post) phía server; hủy phiếu DRAFT không đổi tồn.
 */
@Component({
  selector: 'app-stock-issue', standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, TableModule],
  templateUrl: './stock-issue.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockIssuePage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly canManage = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.STOCK.ISSUE_MANAGEMENT));

  readonly rows = signal<StockIssueResponse[]>([]);
  readonly totalRecords = signal(0);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly actionId = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  private page = 0; private size = 15;

  // Form tạo phiếu: số phiếu sinh một lần cho mỗi phiếu để tránh tạo trùng khi retry.
  voucherNo = 'PX-' + crypto.randomUUID();
  issueType: StockIssueType = 'DAMAGE';
  notes = '';
  keyword = '';
  readonly products = signal<StoreProductManagementItem[]>([]);
  productId = ''; quantity: number | null = null; reason = '';
  readonly items = signal<{ merchantProductId: string; name: string; quantityIssued: number; reason?: string }[]>([]);

  constructor() { queueMicrotask(() => { this.load(); this.search(); }); }

  load(): void {
    this.error.set(null); this.loading.set(true);
    this.api.getStockIssues({ storeId: this.storeContext.currentStoreId() ?? undefined, page: this.page, size: this.size })
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res: any) => {
          const content = Array.isArray(res) ? res : (res?.content ?? []);
          this.rows.set(content);
          this.totalRecords.set(Number(res?.totalElements ?? content.length) || 0);
        },
        error: () => { this.rows.set([]); this.error.set('Không tải được danh sách phiếu xuất kho. Kiểm tra quyền STOCK_ISSUE_MANAGEMENT và cửa hàng đang chọn; không suy diễn là chưa có phiếu nào.'); },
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
    if (!product || this.quantity == null || !(this.quantity > 0)) {
      this.error.set('Chọn sản phẩm và nhập số lượng xuất lớn hơn 0.'); return;
    }
    if (this.items().some(i => i.merchantProductId === product.productId)) {
      this.error.set('Sản phẩm đã có trong phiếu; sửa số lượng bằng cách xóa dòng rồi thêm lại.'); return;
    }
    this.items.update(list => [...list, { merchantProductId: product.productId, name: product.name,
      quantityIssued: this.quantity!, reason: this.reason.trim() || undefined }]);
    this.productId = ''; this.quantity = null; this.reason = ''; this.error.set(null);
  }
  removeItem(index: number): void { this.items.update(list => list.filter((_, i) => i !== index)); }

  create(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!this.canManage() || this.saving() || !storeId || !this.items().length) return;
    this.error.set(null); this.notice.set(null); this.saving.set(true);
    this.api.createStockIssue({ storeId, voucherNo: this.voucherNo, issueType: this.issueType,
      notes: this.notes.trim() || undefined,
      items: this.items().map(({ merchantProductId, quantityIssued, reason }) => ({ merchantProductId, quantityIssued, reason })) })
      .pipe(finalize(() => this.saving.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => { this.notice.set(`Đã tạo phiếu xuất ${r.voucherNo} ở trạng thái ${r.status}. Ghi sổ để trừ tồn kho.`);
          this.items.set([]); this.notes = ''; this.voucherNo = 'PX-' + crypto.randomUUID(); this.load(); },
        error: () => this.error.set('Chưa xác định kết quả tạo phiếu. Tải lại danh sách kiểm tra số phiếu trước khi tạo lại để tránh trùng.'),
      });
  }
  changeDraft(row: StockIssueResponse, action: 'post' | 'cancel'): void {
    if (!this.canManage() || row.status !== 'DRAFT' || this.actionId()) return;
    const label = action === 'post' ? 'ghi sổ (trừ tồn kho)' : 'hủy';
    if (!window.confirm(`Bạn có chắc muốn ${label} phiếu xuất ${row.voucherNo}?`)) return;
    this.actionId.set(row.id); this.error.set(null);
    const req = action === 'post' ? this.api.postStockIssue(row.id) : this.api.cancelStockIssue(row.id);
    req.pipe(finalize(() => this.actionId.set(null)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: () => this.load(),
        error: () => this.error.set('Không cập nhật được phiếu. Tải lại trạng thái trước khi thử lại.') });
  }
  typeLabel(type: string): string {
    return { DAMAGE: 'Hư hỏng', INTERNAL_USE: 'Sử dụng nội bộ', SUPPLIER_RETURN: 'Trả nhà cung cấp', OTHER: 'Khác' }[type] ?? type;
  }
  statusLabel(status: string): string {
    return { DRAFT: 'Nháp', POSTED: 'Đã ghi sổ', CANCELLED: 'Đã hủy' }[status] ?? status;
  }
}
