import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  input,
  output,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  FormBuilder,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import {
  Product,
  ProductRequest,
} from '../../../../../../shared/interfaces/product.interface';
import { Category } from '../../../../../../shared/interfaces/category.interface';
import { CanonicalUnit, ProductKindCapability } from '../../../../../../core/services/products/unit-of-measure.service';
import { ProductUnitConversionPanelComponent } from '../product-unit-conversion-panel/product-unit-conversion-panel.component';

@Component({
  selector: 'app-product-edit-modal',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, DialogModule, ProductUnitConversionPanelComponent],
  templateUrl: './product-edit-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductEditModalComponent {
  private readonly fb = inject(FormBuilder);

  // Inputs
  readonly isOpen = input<boolean>(true);
  readonly product = input<Product | null>(null);
  readonly categories = input<Category[]>([]);
  readonly canonicalUnits = input<CanonicalUnit[]>([]);
  readonly capability = input<ProductKindCapability | null>(null);
  readonly isSubmitting = input<boolean>(false);
  readonly isLoading = input<boolean>(false);

  // Outputs
  readonly cancel = output<void>();
  readonly close = output<void>();
  readonly save = output<{ id: string; data: ProductRequest }>();

  readonly form: FormGroup;

  // Gợi ý đơn vị tính phổ biến
  readonly unitSuggestions: string[] = [
    'PCS',
    'Cái',
    'Chiếc',
    'Chai',
    'Lon',
    'Hộp',
    'Ly',
    'Cốc',
    'Bình',
    'Gói',
    'Bịch',
    'Thùng',
    'Lốc',
    'Kg',
    'Gram',
    'Bó',
    'Cuộn',
    'Phần',
    'Suất',
  ];

  constructor() {
    this.form = this.fb.group({
      name: ['', [Validators.required, Validators.minLength(2)]],
      categoryId: ['', [Validators.required]],
      unitCode: ['PCS', [Validators.required]],
      sku: [''],
      barcode: [''],
      productKind: [''],
      trackInventory: [true],
      status: ['ACTIVE', [Validators.required]],
      taxProfileCode: [''],
      imageUrl: [''],
    });

    effect(() => {
      const open = this.isOpen();
      const p = this.product();

      if (open && p) {
        untracked(() => {
          this.form.reset({
            name: p.name || '',
            categoryId: p.categoryId ? String(p.categoryId) : '',
            unitCode: p.unitCode || p.baseUnit || 'PIECE',
            sku: p.sku || '',
            barcode: p.barcode || '',
            productKind: p.productKind || '',
            trackInventory: p.productKind === 'SERVICE' ? false : (p.trackInventory !== undefined ? p.trackInventory : true),
            status: p.status || 'ACTIVE',
            taxProfileCode: p.taxProfileCode || '',
            imageUrl: p.imageUrl || '',
          });
        });
      }
    });
  }

  onProductKindSelected(kind: string): void {
    if (kind === 'SERVICE') {
      this.form.patchValue({ trackInventory: false });
    }
  }

  onVisibleChange(visible: boolean): void {
    if (!visible) {
      this.cancel.emit();
      this.close.emit();
    }
  }

  onCancel(): void {
    this.cancel.emit();
    this.close.emit();
  }

  onSubmit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const currentProduct = this.product();
    if (!currentProduct) return;

    const val = this.form.value;
    const productKind = val.productKind === 'GOODS' || val.productKind === 'SERVICE' ? val.productKind : undefined;
    const payload: ProductRequest = {
      name: val.name.trim(),
      categoryId: String(val.categoryId),
      unitCode: (val.unitCode || 'PIECE').trim().toUpperCase(),
      sku: val.sku?.trim() || undefined,
      barcode: val.barcode?.trim() || undefined,
      productKind,
      trackInventory: productKind === 'SERVICE' ? false : (val.trackInventory ?? true),
      status: val.status || 'ACTIVE',
      taxProfileCode: val.taxProfileCode?.trim() || undefined,
      imageUrl: val.imageUrl?.trim() || undefined,
    };

    this.save.emit({
      id: String(currentProduct.id),
      data: payload,
    });
  }
}
