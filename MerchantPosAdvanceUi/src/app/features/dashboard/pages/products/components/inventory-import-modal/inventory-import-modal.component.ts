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
import { StockReceiptDraftRequest, StockReceiptResult } from '../../../../../../shared/interfaces/inventory-management.interface';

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
  readonly lotCode = signal('');
  readonly manufacturedAt = signal('');
  readonly expiryAt = signal('');
  readonly selectedProduct = computed(() => this.products().find(item => item.productId === this.productId()));
  readonly lotTracked = computed(() => {
    const mode = this.selectedProduct()?.inventoryTrackingMode || this.selectedProduct()?.storeTrackingMode;
    return mode === 'LOT_TRACKED' || mode === 'BATCH';
  });
  readonly expiryRequired = computed(() => this.lotTracked() && this.selectedProduct()?.pickingPolicy === 'FEFO');
  private searchSequence = 0;
  private submittedStoreId = '';
  readonly items = signal<(StockReceiptDraftRequest['items'][number] & { name: string })[]>([]);
  readonly valid = computed(() => this.items().length > 0);
  ngOnChanges(changes: SimpleChanges) {
    if (this.isOpen && (changes['isOpen'] || changes['storeId'])) {
      if (this.attempted()) return;
      if (!this.storeId) { ++this.searchSequence; this.busy.set(false); }
      this.receiptNo.set('PN-' + crypto.randomUUID());
      this.receiptType = 'PURCHASE'; this.supplierName = ''; this.supplierTaxCode = '';
      this.supplierInvoiceNumber = ''; this.supplierInvoiceDate = ''; this.notes = '';
      this.selectProduct(''); this.quantity.set(1); this.unitCost.set(0); this.items.set([]);
      this.receipt.set(null); this.attempted.set(false); this.error.set(null); this.products.set([]);
      if (this.storeId) this.search('');
    }
  }
  selectProduct(productId: string): void {
    this.productId.set(productId);
    this.lotCode.set('');
    this.manufacturedAt.set('');
    this.expiryAt.set('');
  }

  addItem() {
    const product = this.selectedProduct();
    const quantity = Number(this.quantity()); const cost = Number(this.unitCost());
    if (!product || !Number.isFinite(quantity) || quantity <= 0 || !Number.isFinite(cost) || cost < 0) {
      this.error.set('Chọn sản phẩm, nhập số lượng lớn hơn 0 và giá vốn không âm.'); return;
    }
    if (!this.storeId || (product.storeId && product.storeId !== this.storeId)) {
      this.error.set('Sản phẩm không thuộc điểm kinh doanh đang chọn. Hãy tải lại danh sách.'); return;
    }
    if (product.inventoryTrackingMode === 'UNTRACKED' || product.trackInventory === false) {
      this.error.set('Sản phẩm không theo dõi tồn kho, không thể nhập kho.'); return;
    }
    if (!product.unitCode?.trim()) {
      this.error.set('Chưa xác định được đơn vị cơ sở của sản phẩm.'); return;
    }
    const lotCode = this.lotTracked() ? this.lotCode().trim() : '';
    const manufacturedAt = this.lotTracked() ? this.manufacturedAt() : '';
    const expiryAt = this.lotTracked() ? this.expiryAt() : '';
    if (this.lotTracked() && !lotCode) {
      this.error.set('Nhập mã lô cho sản phẩm theo dõi theo lô.'); return;
    }
    if (this.expiryRequired() && !expiryAt) {
      this.error.set('Nhập hạn sử dụng để xuất theo lô gần hết hạn (FEFO).'); return;
    }
    if ((manufacturedAt && !Number.isFinite(Date.parse(manufacturedAt)))
        || (expiryAt && !Number.isFinite(Date.parse(expiryAt)))
        || (manufacturedAt && expiryAt && Date.parse(expiryAt) <= Date.parse(manufacturedAt))) {
      this.error.set('Hạn sử dụng phải sau ngày sản xuất. Kiểm tra lại thời gian của lô.'); return;
    }
    if (this.items().some(item => item.merchantProductId === product.productId && (item.lotCode ?? '') === lotCode)) {
      this.error.set(lotCode ? 'Mã lô của sản phẩm này đã có trong phiếu.' : 'Sản phẩm đã có trong phiếu.'); return;
    }
    this.items.update(items => [...items, {
      merchantProductId: product.productId, name: product.name, unitCode: product.unitCode,
      quantityReceived: quantity, unitCost: cost,
      ...(lotCode ? { lotCode } : {}),
      ...(manufacturedAt ? { manufacturedAt } : {}),
      ...(expiryAt ? { expiryAt } : {}),
    }]);
    this.selectProduct(''); this.quantity.set(1); this.unitCost.set(0); this.error.set(null);
  }
  removeItem(index: number) { this.items.update(items => items.filter((_, i) => i !== index)); }
  search(keyword: string) {
    if (!this.storeId || this.attempted()) return;
    const storeId = this.storeId;
    const sequence = ++this.searchSequence;
    this.busy.set(true); this.error.set(null);
    this.selectProduct('');
    this.products.set([]);
    this.service.getReceiptProducts(storeId, keyword.trim()).pipe(
      finalize(() => { if (sequence === this.searchSequence) this.busy.set(false); }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: items => { if (sequence === this.searchSequence && storeId === this.storeId) this.products.set(items); },
      error: () => {
        if (sequence === this.searchSequence && storeId === this.storeId) this.error.set('Không thể tải sản phẩm của cửa hàng.');
      },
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
      notes: this.notes.trim() || undefined, items: this.items().map(({ name, ...item }) => item) })
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
        next: receipt => this.receipt.set(receipt),
        error: () => this.error.set('Chưa xác định kết quả tạo phiếu. Kiểm tra phiếu đã tạo theo số phiếu trước khi thao tác tiếp.'),
      });
  }
  canResume(): boolean {
    return !!this.storeId && this.storeId === this.submittedStoreId;
  }
  inspect() {
    if (this.busy() || !this.canResume()) return;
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
    if (!receipt || this.busy() || !this.canResume()) return;
    if (receipt.status === 'POSTED') { this.attempted.set(false); this.save.emit(receipt); return; }
    this.busy.set(true); this.error.set(null);
    this.service.postReceipt(receipt.id).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => { this.receipt.set(result); if (result.status === 'POSTED') { this.attempted.set(false); this.save.emit(result); } },
      error: () => this.error.set('Chưa xác nhận ghi sổ. Kiểm tra phiếu đã tạo trước khi thử lại.'),
    });
  }
}
