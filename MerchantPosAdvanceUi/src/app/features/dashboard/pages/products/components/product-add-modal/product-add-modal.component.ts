import { Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { SearchSelectComponent } from '../../../../../../shared/components/search-select/search-select.component';
import { Category } from '../../../../../../shared/interfaces/category.interface';
import {
  CanonicalUnit,
  ProductKindCapability,
  resolveDefaultProductKind,
} from '../../../../../../core/services/products/unit-of-measure.service';

export interface ProductDraft {
  baseSalePrice: number;
  categoryId: string;
  name: string;
  baseUnit: string;
  description: string;
  sku?: string;
  barcode?: string;
  taxProfileCode?: string;
  imageUrl?: string;
  productKind: 'GOODS' | 'SERVICE';
  trackInventory: boolean;
  status: 'ACTIVE' | 'INACTIVE';
}

@Component({
  selector: 'app-product-add-modal',
  imports: [FormsModule, AppModalComponent, SearchSelectComponent],
  templateUrl: './product-add-modal.component.html',
})
export class ProductAddModalComponent {
  readonly isOpen = input(false);
  readonly categories = input<Category[]>([]);
  readonly capability = input<ProductKindCapability | null>(null);
  readonly canonicalUnits = input<CanonicalUnit[]>([]);
  readonly cancel = output<void>();
  readonly close = output<void>();
  readonly confirm = output<ProductDraft>();
  readonly categoryId = signal('');
  readonly name = signal('');
  readonly baseUnit = signal('');
  readonly description = signal('');
  readonly baseSalePrice = signal<number | null>(null);
  readonly sku = signal('');
  readonly barcode = signal('');
  readonly taxProfileCode = signal('');
  readonly imageUrl = signal('');
  readonly productKind = signal<'GOODS' | 'SERVICE' | ''>('');
  readonly trackInventory = signal(true);
  readonly status = signal<'ACTIVE' | 'INACTIVE'>('ACTIVE');

  readonly activeUnits = computed(() =>
    this.canonicalUnits().filter((u) => u.status === 'ACTIVE'),
  );

  readonly isCapabilityBlocked = computed(() => {
    const cap = this.capability();
    return cap !== null && !cap.configured;
  });

  readonly isSingleKindLocked = computed(() => {
    const cap = this.capability();
    return cap !== null && cap.configured && (cap.mode === 'GOODS_ONLY' || cap.mode === 'SERVICE_ONLY');
  });

  readonly allowedKinds = computed<('GOODS' | 'SERVICE')[]>(() => {
    const cap = this.capability();
    if (!cap) return ['GOODS', 'SERVICE'];
    return cap.allowedKinds;
  });

  constructor() {
    effect(() => {
      const open = this.isOpen();
      const cap = this.capability();
      if (open && cap) {
        untracked(() => {
          const autoKind = resolveDefaultProductKind(cap);
          if (autoKind) {
            this.productKind.set(autoKind);
            if (autoKind === 'SERVICE') {
              this.trackInventory.set(false);
            }
          }
        });
      }
    });
  }

  onProductKindChange(kind: 'GOODS' | 'SERVICE' | ''): void {
    this.productKind.set(kind);
    if (kind === 'SERVICE') {
      this.trackInventory.set(false);
    }
  }

  get hasValidPrice(): boolean {
    const price = this.baseSalePrice();
    return price !== null && Number.isFinite(price) && price > 0;
  }

  get isValid(): boolean {
    if (this.isCapabilityBlocked()) return false;
    return this.categories().some(category => category.id === this.categoryId())
      && !!this.name().trim() && !!this.baseUnit().trim() && this.hasValidPrice && !!this.productKind();
  }

  onCancel() {
    this.cancel.emit();
  }

  onConfirm() {
    const price = this.baseSalePrice();
    const productKind = this.productKind();
    if (!this.isValid || price === null || !productKind) return;
    const sku = this.sku().trim();
    const barcode = this.barcode().trim();
    const taxProfileCode = this.taxProfileCode().trim();
    const imageUrl = this.imageUrl().trim();

    this.confirm.emit({
      categoryId: this.categoryId(),
      baseSalePrice: price,
      name: this.name().trim(),
      baseUnit: this.baseUnit().trim(),
      description: this.description().trim(),
      ...(sku ? { sku } : {}),
      ...(barcode ? { barcode } : {}),
      ...(taxProfileCode ? { taxProfileCode } : {}),
      ...(imageUrl ? { imageUrl } : {}),
      productKind,
      trackInventory: productKind === 'GOODS' && this.trackInventory(),
      status: this.status(),
    });
  }
}
