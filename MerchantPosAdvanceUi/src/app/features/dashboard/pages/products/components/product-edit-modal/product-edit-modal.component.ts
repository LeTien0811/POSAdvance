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
import { PRODUCT_TYPES } from '../../../../../../shared/interfaces/product-type.interface';

@Component({
  selector: 'app-product-edit-modal',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, DialogModule],
  templateUrl: './product-edit-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductEditModalComponent {
  private readonly fb = inject(FormBuilder);

  // Inputs
  readonly isOpen = input<boolean>(true);
  readonly product = input<Product | null>(null);
  readonly categories = input<Category[]>([]);
  readonly isSubmitting = input<boolean>(false);
  readonly isLoading = input<boolean>(false);

  // Outputs
  readonly cancel = output<void>();
  readonly close = output<void>();
  readonly save = output<{ id: string; data: ProductRequest }>();

  readonly form: FormGroup;
  readonly productTypes = PRODUCT_TYPES;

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
      trackInventory: [true],
      status: ['ACTIVE', [Validators.required]],
      taxProfileCode: [''],
      productType: [''],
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
            unitCode: p.unitCode || p.baseUnit || 'PCS',
            sku: p.sku || '',
            barcode: p.barcode || '',
            trackInventory: p.trackInventory !== undefined ? p.trackInventory : true,
            status: p.status || 'ACTIVE',
            taxProfileCode: p.taxProfileCode || '',
            productType: p.productType || '',
            imageUrl: p.imageUrl || '',
          });
        });
      }
    });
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
    const payload: ProductRequest = {
      name: val.name.trim(),
      categoryId: String(val.categoryId),
      unitCode: (val.unitCode || 'PCS').trim().toUpperCase(),
      sku: val.sku?.trim() || undefined,
      barcode: val.barcode?.trim() || undefined,
      trackInventory: val.trackInventory ?? true,
      status: val.status || 'ACTIVE',
      taxProfileCode: val.taxProfileCode?.trim() || undefined,
      imageUrl: val.imageUrl?.trim() || undefined,
      // Bỏ trống = giữ nguyên phân loại cũ ở backend, không suy diễn mặc định.
      productType: val.productType || undefined,
    };

    this.save.emit({
      id: String(currentProduct.id),
      data: payload,
    });
  }
}
