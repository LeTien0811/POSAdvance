import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, Input, OnChanges, SimpleChanges, Output, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';
import { StockReceiptResult } from '../../../../../../shared/interfaces/inventory-management.interface';

@Component({
  selector: 'app-inventory-import-modal', standalone: true,
  imports: [CommonModule, FormsModule, AppModalComponent],
  templateUrl: './inventory-import-modal.component.html', changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryImportModalComponent implements OnChanges {
  private readonly authorization = inject(AuthorizationFacade);
  @Input() isOpen = false;
  @Input() storeId = '';
  @Output() save = new EventEmitter<StockReceiptResult>();
  @Output() cancel = new EventEmitter<void>();
  private readonly service = inject(InventoryManagementService);
  private readonly destroyRef = inject(DestroyRef);
  readonly products = signal<StoreProductManagementItem[]>([]);
  readonly busy = signal(false);
  readonly attempted = signal(false);
  readonly error = signal<string | null>(null);
  readonly receipt = signal<StockReceiptResult | null>(null);
  readonly receiptNo = signal('');
  receiptType: 'OPENING_BALANCE' | 'PURCHASE' = 'PURCHASE';
  supplierName = ''; supplierTaxCode = ''; supplierInvoiceNumber = ''; supplierInvoiceDate = ''; notes = '';
  readonly productId = signal('');
  readonly quantity = signal(1);
  readonly unitCost = signal(0);
  private submittedStoreId = '';
  readonly items = signal<{merchantProductId: string; name: string; quantityReceived: number; unitCost: number}[]>([]);
  readonly valid = computed(() => this.items().length > 0);
  ngOnChanges(changes: SimpleChanges) {
    if (this.isOpen && (changes['isOpen'] || changes['storeId'])) {
      if (this.attempted()) return;
      this.receiptNo.set('PN-' + crypto.randomUUID());
      this.receiptType = 'PURCHASE'; this.supplierName = ''; this.supplierTaxCode = '';
      this.supplierInvoiceNumber = ''; this.supplierInvoiceDate = ''; this.notes = '';
      this.productId.set(''); this.quantity.set(1); this.unitCost.set(0); this.items.set([]);
      this.receipt.set(null); this.attempted.set(false); this.error.set(null); this.products.set([]);
      if (this.storeId) this.search('');
    }
  }
  addItem() {
    const product = this.products().find(item => item.productId === this.productId());
    const quantity = Number(this.quantity()); const cost = Number(this.unitCost());
    if (!product || !Number.isFinite(quantity) || quantity <= 0 || !Number.isFinite(cost) || cost < 0) {
      this.error.set('Chọn sản phẩm, nhập số lượng lớn hơn 0 và giá vốn không âm.'); return;
    }
    if (this.items().some(item => item.merchantProductId === product.productId)) {
      this.error.set('Sản phẩm đã có trong phiếu.'); return;
    }
    this.items.update(items => [...items, {merchantProductId: product.productId, name: product.name, quantityReceived: quantity, unitCost: cost}]);
    this.productId.set(''); this.quantity.set(1); this.unitCost.set(0); this.error.set(null);
  }
  removeItem(index: number) { this.items.update(items => items.filter((_, i) => i !== index)); }
  search(keyword: string) {
    this.busy.set(true); this.error.set(null);
    this.service.getReceiptProducts(this.storeId, keyword.trim()).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => this.products.set(items), error: () => this.error.set('Không thể tải sản phẩm của cửa hàng.'),
    });
  }
  create() {
    if (!this.authorization.can(PERMISSIONS.STOCK.RECEIPT_MANAGEMENT)) return;
    if (!this.storeId || !this.valid() || this.busy() || this.attempted()) return;
    this.submittedStoreId = this.storeId;
    this.attempted.set(true); this.busy.set(true); this.error.set(null);
    this.service.createReceipt({ storeId: this.storeId, receiptNo: this.receiptNo(), receiptType: this.receiptType,
      supplierName: this.supplierName.trim() || undefined, supplierTaxCode: this.supplierTaxCode.trim() || undefined,
      supplierInvoiceNumber: this.supplierInvoiceNumber.trim() || undefined, supplierInvoiceDate: this.supplierInvoiceDate || undefined,
      notes: this.notes.trim() || undefined, items: this.items().map(({merchantProductId, quantityReceived, unitCost}) => ({merchantProductId, quantityReceived, unitCost})) })
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
        next: receipt => this.receipt.set(receipt),
        error: () => this.error.set('Chưa xác định kết quả tạo phiếu. Kiểm tra phiếu đã tạo theo số phiếu trước khi thao tác tiếp.'),
      });
  }
  inspect() {
    if (this.busy()) return;
    this.busy.set(true); this.error.set(null);
    this.service.findReceipt(this.submittedStoreId, this.receiptNo()).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: receipt => {
        if (receipt) this.receipt.set(receipt);
        else this.error.set('Chưa tìm thấy số phiếu. Kiểm tra lại sau trước khi tạo phiếu mới.');
      }, error: () => this.error.set('Không thể kiểm tra phiếu. Giữ nguyên số phiếu để đối chiếu.'),
    });
  }
  post() {
    if (!this.authorization.can(PERMISSIONS.STOCK.RECEIPT_MANAGEMENT)) return;
    const receipt = this.receipt();
    if (!receipt || this.busy()) return;
    if (receipt.status === 'POSTED') { this.attempted.set(false); this.save.emit(receipt); return; }
    this.busy.set(true); this.error.set(null);
    this.service.postReceipt(receipt.id).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => { this.receipt.set(result); if (result.status === 'POSTED') { this.attempted.set(false); this.save.emit(result); } },
      error: () => this.error.set('Chưa xác nhận ghi sổ. Kiểm tra phiếu đã tạo trước khi thử lại.'),
    });
  }
}
