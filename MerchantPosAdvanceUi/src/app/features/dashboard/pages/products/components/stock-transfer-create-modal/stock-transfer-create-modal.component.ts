import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  EventEmitter,
  Input,
  OnInit,
  Output,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';
import {
  StockTransferResponse,
  StockTransferRequest,
} from '../../../../../../shared/interfaces/inventory-management.interface';

@Component({
  selector: 'app-stock-transfer-create-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, AppModalComponent],
  templateUrl: './stock-transfer-create-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StockTransferCreateModalComponent implements OnInit {
  @Input() isOpen = false;
  @Input() set defaultFromStoreId(id: string | null) {
    if (id) {
      this.fromStoreId.set(id);
      this.loadProducts(id);
    }
  }

  @Output() save = new EventEmitter<StockTransferResponse>();
  @Output() cancel = new EventEmitter<void>();

  private readonly inventoryService = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly destroyRef = inject(DestroyRef);

  readonly fromStoreId = signal<string>('');
  readonly toStoreId = signal<string>('');
  readonly transferNo = signal<string>('');
  readonly notes = signal<string>('');

  // Sản phẩm của kho nguồn
  readonly availableProducts = signal<StoreProductManagementItem[]>([]);
  readonly isProductsLoading = signal(false);
  readonly productSearchKeyword = signal('');

  // Mặt hàng đã chọn vào phiếu
  readonly selectedItems = signal<
    Array<{
      product: StoreProductManagementItem;
      quantity: number;
      notes?: string;
    }>
  >([]);

  // Lựa chọn tạm thời để thêm vào danh sách
  readonly selectedProductId = signal<string>('');
  readonly itemQuantity = signal<number>(1);
  readonly itemNotes = signal<string>('');

  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);

  // Danh sach cua hang nguon hop le (actor phai co quyen TRANSFER_CREATE duoc backend xac nhan tai store do)
  readonly sourceStores = computed(() => {
    return this.storeContext.stores().filter(
      (store) =>
        this.authorization.canAtStore(
          PERMISSIONS.STOCK.TRANSFER_MANAGEMENT,
          store.storeId,
        ),
    );
  });

  // Kiem tra quyen tao tai kho nguon da chon
  readonly canCreateAtFromStore = computed(() => {
    const fromId = this.fromStoreId();
    if (!fromId) return false;
    return this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_MANAGEMENT,
      fromId,
    );
  });

  // Danh sách cửa hàng hợp lệ cho kho đích (không trùng với kho xuất)
  readonly destinationStores = computed(() =>
    this.storeContext.stores().filter((s) => s.storeId !== this.fromStoreId()),
  );

  readonly canTransfer = computed(() => this.canCreateAtFromStore());

  readonly isValid = computed(() => {
    const fromId = this.fromStoreId();
    const toId = this.toStoreId();
    const tNo = this.transferNo().trim();
    const items = this.selectedItems();

    return (
      !!fromId &&
      !!toId &&
      fromId !== toId &&
      this.canCreateAtFromStore() &&
      !!tNo &&
      items.length > 0 &&
      items.every(
        (i) => Number.isSafeInteger(i.quantity) && i.quantity > 0,
      )
    );
  });

  ngOnInit() {
    this.generateNewTransferNo();
    const currentId = this.storeContext.currentStoreId();
    if (currentId && !this.fromStoreId()) {
      this.fromStoreId.set(currentId);
      this.loadProducts(currentId);
    }
  }

  generateNewTransferNo() {
    const today = new Date();
    const ymd = today.toISOString().slice(0, 10).replace(/-/g, '');
    const rand = Math.random().toString(36).substring(2, 7).toUpperCase();
    this.transferNo.set(`TRF-${ymd}-${rand}`);
  }

  onFromStoreChange(newFromId: string) {
    this.fromStoreId.set(newFromId);
    if (this.toStoreId() === newFromId) {
      this.toStoreId.set('');
    }
    this.selectedItems.set([]);
    this.selectedProductId.set('');
    this.loadProducts(newFromId);
  }

  loadProducts(storeId: string) {
    if (!storeId) {
      this.availableProducts.set([]);
      return;
    }
    this.isProductsLoading.set(true);
    this.inventoryService
      .getReceiptProducts(storeId, this.productSearchKeyword())
      .pipe(
        finalize(() => this.isProductsLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (prods) => this.availableProducts.set(prods || []),
        error: () => this.errorMessage.set('Không thể tải danh sách sản phẩm của kho xuất.'),
      });
  }

  onProductSearch(keyword: string) {
    this.productSearchKeyword.set(keyword);
    if (this.fromStoreId()) {
      this.loadProducts(this.fromStoreId());
    }
  }

  addItem() {
    const pId = this.selectedProductId();
    const qty = this.itemQuantity();
    if (!pId || qty <= 0) return;

    const prod = this.availableProducts().find((p) => p.productId === pId);
    if (!prod) return;

    // Nếu đã có trong danh sách thì tăng số lượng
    const existingIndex = this.selectedItems().findIndex(
      (i) => i.product.productId === prod.productId,
    );

    if (existingIndex >= 0) {
      const updated = [...this.selectedItems()];
      updated[existingIndex].quantity += qty;
      this.selectedItems.set(updated);
    } else {
      this.selectedItems.update((curr) => [
        ...curr,
        {
          product: prod,
          quantity: qty,
          notes: this.itemNotes().trim() || undefined,
        },
      ]);
    }

    // Reset picker
    this.selectedProductId.set('');
    this.itemQuantity.set(1);
    this.itemNotes.set('');
  }

  removeItem(index: number) {
    this.selectedItems.update((curr) => curr.filter((_, idx) => idx !== index));
  }

  updateItemQuantity(index: number, newQty: number) {
    if (newQty <= 0) return;
    this.selectedItems.update((curr) =>
      curr.map((item, idx) => (idx === index ? { ...item, quantity: newQty } : item)),
    );
  }

  onSubmit() {
    if (!this.isValid() || this.submitting()) return;

    if (!this.canCreateAtFromStore()) {
      this.errorMessage.set(
        'Bạn không có quyền tạo phiếu điều chuyển tại chi nhánh xuất đã chọn (yêu cầu STOCK_TRANSFER_MANAGEMENT).',
      );
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    const payload: StockTransferRequest = {
      fromStoreId: this.fromStoreId(),
      toStoreId: this.toStoreId(),
      transferNo: this.transferNo().trim(),
      notes: this.notes().trim() || undefined,
      items: this.selectedItems().map((i) => ({
        merchantProductId: i.product.productId,
        quantity: i.quantity,
        notes: i.notes,
      })),
    };

    this.inventoryService
      .createStockTransfer(payload)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.resetForm();
          this.save.emit(res);
        },
        error: (err) => {
          if (err?.status === 409) {
            this.errorMessage.set(`Số phiếu chuyển '${payload.transferNo}' đã tồn tại. Vui lòng đổi số phiếu khác.`);
          } else if (err?.status === 403) {
            const msg = err?.error?.message || err?.message || '';
            if (msg.includes('STOCK_TRANSFER_STORE_POLICY_UNVERIFIED')) {
              this.errorMessage.set(
                'Chính sách điều chuyển cho nhân viên chi nhánh đang chờ Chủ Merchant kích hoạt (STOCK_TRANSFER_STORE_POLICY_UNVERIFIED).',
              );
            } else {
              this.errorMessage.set('Bạn không có quyền tạo phiếu điều chuyển kho (yêu cầu quyền INVENTORY_TRANSFER từ Chủ Merchant).');
            }
          } else if (err?.status === 400) {
            this.errorMessage.set(
              err?.error?.message ||
                err?.error ||
                'Thông tin phiếu không hợp lệ: kiểm tra lại chi nhánh hoặc số lượng tồn kho.',
            );
          } else {
            this.errorMessage.set('Không thể kết nối đến máy chủ để tạo phiếu điều chuyển.');
          }
        },
      });
  }

  onClose() {
    if (!this.submitting()) {
      this.cancel.emit();
    }
  }

  private resetForm() {
    this.generateNewTransferNo();
    this.toStoreId.set('');
    this.notes.set('');
    this.selectedItems.set([]);
    this.selectedProductId.set('');
    this.itemQuantity.set(1);
    this.itemNotes.set('');
    this.errorMessage.set(null);
  }
}
