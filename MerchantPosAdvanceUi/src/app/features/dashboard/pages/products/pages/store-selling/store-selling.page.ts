import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreSellingPolicyService } from '../../../../../../core/services/products/store-selling-policy.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';

/** Bật/tắt bán theo Store; mặc định không có dòng là được bán. Server chặn quyền. */
@Component({ selector: 'app-store-selling', standalone: true, imports: [CommonModule, FormsModule],
  templateUrl: './store-selling.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' } })
export class StoreSellingPage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly inventory = inject(InventoryManagementService);
  private readonly policy = inject(StoreSellingPolicyService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly canView = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.PRODUCT.CATALOG));
  readonly canEdit = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.PRODUCT.MANAGEMENT));
  readonly products = signal<StoreProductManagementItem[]>([]);
  readonly disabled = signal<Set<string>>(new Set());
  readonly loading = signal(false); readonly error = signal<string|null>(null); readonly notice = signal<string|null>(null);
  keyword = ''; private seq = 0; private lastStore: string|null|undefined = undefined;
  constructor() {
    effect(() => { const s = this.storeContext.currentStoreId();
      if (this.lastStore === undefined) { this.lastStore = s; return; }
      if (s === this.lastStore) return; this.lastStore = s; this.seq++;
      this.products.set([]); this.disabled.set(new Set()); this.error.set(null);
      queueMicrotask(() => this.load()); });
    effect(() => { if (this.canView()) queueMicrotask(() => this.load()); });
  }
  load(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!storeId || !this.canView()) return;
    const seq = ++this.seq; this.loading.set(true); this.error.set(null);
    this.inventory.getReceiptProducts(storeId, this.keyword.trim()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => { if (seq !== this.seq) return; this.products.set(items ?? []);
        this.policy.list(storeId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
          next: rows => { if (seq === this.seq) { this.disabled.set(new Set((rows??[]).filter(r=>!r.sellingEnabled).map(r=>r.merchantProductId))); this.loading.set(false); } },
          error: () => { if (seq === this.seq) { this.error.set('Không tải được chính sách bán của cửa hàng.'); this.loading.set(false); } } }); },
      error: () => { if (seq === this.seq) { this.error.set('Không tải được sản phẩm của cửa hàng đang chọn.'); this.loading.set(false); } } });
  }
  isEnabled(p: StoreProductManagementItem): boolean { return !this.disabled().has(p.productId); }
  toggle(p: StoreProductManagementItem, enabled: boolean): void {
    const storeId = this.storeContext.currentStoreId();
    if (!storeId || !this.canEdit()) return;
    this.policy.update({ storeId, merchantProductId: p.productId, sellingEnabled: enabled })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => { const s = new Set(this.disabled()); enabled ? s.delete(p.productId) : s.add(p.productId);
          this.disabled.set(s); this.notice.set(enabled ? 'Đã bật bán tại cửa hàng.' : 'Đã tắt bán tại cửa hàng.'); },
        error: () => this.error.set('Không cập nhật được chính sách bán.') });
  }
}
