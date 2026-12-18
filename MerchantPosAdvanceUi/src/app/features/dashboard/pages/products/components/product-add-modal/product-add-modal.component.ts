import { ProductUnitSelectComponent } from '../product-unit-select/product-unit-select.component';
import { Component, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { SearchSelectComponent } from '../../../../../../shared/components/search-select/search-select.component';
import { Category } from '../../../../../../shared/interfaces/category.interface';
import { PRODUCT_TYPES, ProductTypeCode } from '../../../../../../shared/interfaces/product-type.interface';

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
  trackInventory: boolean;
  productType: ProductTypeCode;
  status: 'ACTIVE' | 'INACTIVE';
}

@Component({
  selector: 'app-product-add-modal',
  imports: [ProductUnitSelectComponent, FormsModule, AppModalComponent, SearchSelectComponent],
  templateUrl: './product-add-modal.component.html',
})
export class ProductAddModalComponent {
  readonly isOpen = input(false);
  readonly categories = input<Category[]>([]);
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
  readonly trackInventory = signal(true);
  readonly status = signal<'ACTIVE' | 'INACTIVE'>('ACTIVE');
  readonly productTypes = PRODUCT_TYPES;
  readonly productType = signal<ProductTypeCode>('MERCHANDISE');

  get hasValidPrice(): boolean {
    const price = this.baseSalePrice();
    return price !== null && Number.isFinite(price) && price > 0;
  }

  get isValid(): boolean {
    return this.categories().some(category => category.id === this.categoryId())
      && !!this.name().trim() && !!this.baseUnit().trim() && this.hasValidPrice;
  }

  onCancel() {
    this.cancel.emit();
  }

  onConfirm() {
    const price = this.baseSalePrice();
    if (!this.isValid || price === null) return;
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
      trackInventory: this.trackInventory(),
      productType: this.productType(),
      status: this.status(),
    });
  }
}
