import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { InputNumberModule } from 'primeng/inputnumber';
import { SelectModule } from 'primeng/select';
import { CheckboxModule } from 'primeng/checkbox';
import { ProductTemplateService } from '../../../../../../core/services/products/product-template.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import {
  ProductTemplate, VAT_OPTIONS,
} from '../../../../../../shared/interfaces/product-template.interface';
import { PRODUCT_TYPES, ProductTypeCode } from '../../../../../../shared/interfaces/product-type.interface';

/**
 * WP-03/04: khám phá mẫu sản phẩm tham chiếu và adopt thành Product của
 * Merchant. Danh mục tham chiếu hệ thống quản lý ở trang Danh mục
 * (/products/categories) qua category.service hiện có.
 */
@Component({
  selector: 'app-product-templates-page',
  standalone: true,
  imports: [FormsModule, TableModule, ButtonModule, DialogModule, InputTextModule,
    InputNumberModule, SelectModule, CheckboxModule],
  templateUrl: './product-templates.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductTemplatesPage implements OnInit {
  private readonly service = inject(ProductTemplateService);
  private readonly categoryService = inject(CategoryService);
  // Dropdown danh mục thật từ category.service (không nhập mã thủ công).
  readonly categoryOptions = signal<{ label: string; value: string }[]>([]);
  readonly vatOptions = VAT_OPTIONS;
  readonly productTypeOptions = PRODUCT_TYPES.map(t => ({ label: t.labelVi, value: t.code }));
  readonly templates = signal<ProductTemplate[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  keyword = '';
  categoryId = '';
  page = 0;
  readonly size = 20;

  readonly adoptTarget = signal<ProductTemplate | null>(null);
  readonly adopting = signal(false);
  form = { initialPrice: null as number | null, vatClassification: 'RATE_8',
    unitCode: '', sku: '', barcode: '', trackInventory: true, productKind: 'GOODS' as 'GOODS'|'SERVICE', productType: 'MERCHANDISE' as ProductTypeCode };

  ngOnInit(): void { this.loadCategories(); this.load(); }

  private loadCategories(): void {
    this.categoryService.getCategoriesPaged({ page: 0, size: 100 }).subscribe({
      next: (res: any) => {
        const items = res?.items ?? res?.content ?? res?.data?.content ?? [];
        this.categoryOptions.set(items.map((c: any) => ({
          label: c.name ?? c.code ?? String(c.id), value: String(c.id),
        })));
      },
      error: () => this.categoryOptions.set([]),
    });
  }

  categoryLabel(id?: string): string {
    return this.categoryOptions().find(o => o.value === String(id))?.label ?? id ?? '—';
  }

  load(): void {
    this.loading.set(true); this.error.set('');
    this.service.list(this.keyword.trim(), (this.categoryId ?? '').trim(), this.page, this.size).subscribe({
      next: (res: any) => { this.templates.set(res?.data ?? res ?? []); this.loading.set(false); },
      error: () => { this.error.set('Không tải được danh sách mẫu sản phẩm.'); this.loading.set(false); },
    });
  }

  search(): void { this.page = 0; this.load(); }
  nextPage(): void { this.page++; this.load(); }
  prevPage(): void { if (this.page > 0) { this.page--; this.load(); } }

  openAdopt(t: ProductTemplate): void {
    this.notice.set(''); this.error.set('');
    this.form = { initialPrice: null, vatClassification: 'RATE_8', unitCode: '',
      sku: '', barcode: '', trackInventory: true, productKind: 'GOODS', productType: 'MERCHANDISE' };
    this.adoptTarget.set(t);
  }

  submitAdopt(): void {
    const t = this.adoptTarget();
    if (!t || !this.form.initialPrice || this.form.initialPrice <= 0) {
      this.error.set('Vui lòng nhập giá bán lớn hơn 0.'); return;
    }
    this.adopting.set(true);
    this.service.adopt(t.templateId, {
      initialPrice: this.form.initialPrice,
      vatClassification: this.form.vatClassification,
      unitCode: this.form.unitCode || undefined,
      sku: this.form.sku || undefined,
      barcode: this.form.barcode || undefined,
      trackInventory: this.form.productKind === 'SERVICE' ? false : this.form.trackInventory,
      productKind: this.form.productKind,
      productType: this.form.productType,
    }).subscribe({
      next: () => {
        this.adopting.set(false); this.adoptTarget.set(null);
        this.notice.set(`Đã tạo sản phẩm từ mẫu "${t.name}". Sản phẩm chưa có tồn kho — hãy nhập kho ở mục Tồn kho.`);
      },
      error: (e: any) => {
        this.adopting.set(false);
        this.error.set(e?.status === 409
          ? 'Mẫu này đã được doanh nghiệp của bạn sử dụng trước đó. Hãy mở danh sách Sản phẩm để chỉnh sửa, hoặc tạo sản phẩm mới thủ công nếu cần biến thể riêng.'
          : 'Không tạo được sản phẩm từ mẫu. Vui lòng kiểm tra giá, VAT và thử lại.');
      },
    });
  }
}
