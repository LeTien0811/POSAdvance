import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import {
  ProductAdoptionPreviewDto,
  ProductAdoptionRequest,
} from '../../../../../../shared/interfaces/product-adoption.interface';
import { ProductTrackingMode } from '../../../../../../shared/interfaces/lot-management.interface';
import { ProductAdoptionService } from '../../../../../../core/services/products/product-adoption.service';
import { ProductService } from '../../../../../../core/services/products/products.service';
import {
  ProductKind,
  ProductKindCapability,
  resolveDefaultProductKind,
  SystemProductTemplate,
  UnitOfMeasureService,
} from '../../../../../../core/services/products/unit-of-measure.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';

@Component({
  selector: 'app-product-adopt-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, DialogModule, ButtonModule, TagModule, SkeletonModule],
  templateUrl: './product-adopt-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductAdoptModalComponent {
  private readonly adoptionService = inject(ProductAdoptionService);
  private readonly productService = inject(ProductService);
  private readonly uomService = inject(UnitOfMeasureService);
  private readonly storeContextService = inject(StoreContextService);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);

  // Inputs & Outputs
  readonly isOpen = input<boolean>(false);
  readonly initialSourceProductId = input<string | null>(null);
  readonly close = output<void>();
  readonly adoptionComplete = output<{ productId: string }>();

  // Wizard Step: 1 (Select & Preview), 2 (Pricing & Stock Isolation), 3 (Tracking & Policy), 4 (Summary & Confirm)
  readonly currentStep = signal<number>(1);
  readonly isLoading = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Form State
  readonly targetStoreId = signal<string>('');
  readonly sourceProductId = signal<string>('');
  readonly preview = signal<ProductAdoptionPreviewDto | null>(null);

  // Pricing & Settings
  readonly localBasePrice = signal<number>(0);
  readonly trackingMode = signal<ProductTrackingMode>('QUANTITY_TRACKED');
  readonly initialStockQty = signal<number>(0);
  readonly lowStockThreshold = signal<number>(10);
  readonly isSellableImmediately = signal<boolean>(true);

  // Kết nối API thật CP-02: GET /api/v1/products/templates & POST /api/v1/products/templates/{id}/adopt
  readonly isBackendAdoptImplemented = signal<boolean>(true);
  readonly systemTemplates = signal<SystemProductTemplate[]>([]);
  readonly capability = signal<ProductKindCapability | null>(null);
  readonly selectedProductKind = signal<ProductKind | ''>('');
  readonly selectedCategoryId = signal<string>('');
  readonly selectedVatClassification = signal<string>('RATE_8');

  readonly stores = computed(() => this.storeContextService.stores());

  constructor() {
    effect(() => {
      const open = this.isOpen();
      const initId = this.initialSourceProductId();

      if (open) {
        untracked(() => {
          this.currentStep.set(1);
          this.errorMessage.set(null);
          this.preview.set(null);
          const defaultStore =
            this.storeContextService.currentStoreId() ||
            this.stores()[0]?.storeId ||
            this.stores()[0]?.id ||
            '';
          this.targetStoreId.set(defaultStore);

          this.loadTemplatesAndCapability();
          if (initId) {
            this.sourceProductId.set(initId);
            this.loadPreview();
          }
        });
      }
    });
  }

  private loadTemplatesAndCapability(): void {
    this.uomService
      .getProductCapabilities()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (cap) => {
          this.capability.set(cap);
          const def = resolveDefaultProductKind(cap);
          if (def && !this.selectedProductKind()) {
            this.selectedProductKind.set(def);
          }
        },
        error: () => this.capability.set(null),
      });
    this.uomService
      .listSystemTemplates()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (list) => this.systemTemplates.set(list),
        error: () => this.systemTemplates.set([]),
      });
  }

  loadPreview(): void {
    const prodId = this.sourceProductId().trim();
    if (!prodId) return;
    const found = this.systemTemplates().find((t) => t.templateId === prodId);
    if (found) {
      this.preview.set({
        sourceProductId: found.templateId,
        productName: found.name,
        sku: found.sku ?? '',
        unitCode: found.unitCode,
        merchantBasePrice: 0,
        recommendedStorePrice: 0,
      });
      if (found.productKind) {
        this.selectedProductKind.set(found.productKind);
      }
      if (found.categoryId) {
        this.selectedCategoryId.set(found.categoryId);
      }
      if (found.vatClassification) {
        this.selectedVatClassification.set(found.vatClassification);
      }
      return;
    }
    this.errorMessage.set('Không tìm thấy sản phẩm mẫu SYSTEM tương ứng trong danh mục khả dụng.');
  }

  goToStep2(): void {
    if (!this.sourceProductId()) {
      this.errorMessage.set('Vui lòng chọn hoặc nhập mã sản phẩm nguồn.');
      return;
    }
    if (!this.targetStoreId()) {
      this.errorMessage.set('Vui lòng chọn cửa hàng tiếp nhận.');
      return;
    }
    this.errorMessage.set(null);
    this.currentStep.set(2);
  }

  goToStep3(): void {
    if (this.localBasePrice() <= 0) {
      this.errorMessage.set('Giá bán tại cửa hàng phải lớn hơn 0 VND.');
      return;
    }
    this.errorMessage.set(null);
    this.currentStep.set(3);
  }

  goToStep4(): void {
    this.errorMessage.set(null);
    this.currentStep.set(4);
  }

  submitAdoption(): void {
    const templateId = this.sourceProductId().trim();
    if (!templateId || this.localBasePrice() <= 0) {
      this.errorMessage.set('Vui lòng chọn sản phẩm mẫu và nhập giá khởi tạo lớn hơn 0.');
      return;
    }
    const kind = this.selectedProductKind() || resolveDefaultProductKind(this.capability());
    if (!kind) {
      this.errorMessage.set('Vui lòng chọn loại Hàng hóa hoặc Dịch vụ cho sản phẩm tiếp nhận.');
      return;
    }

    this.isSubmitting.set(true);
    this.errorMessage.set(null);

    this.uomService
      .adoptSystemTemplate(templateId, {
        categoryId: this.selectedCategoryId() || undefined,
        productKind: kind,
        trackInventory: kind === 'GOODS',
        vatClassification: this.selectedVatClassification() || undefined,
        initialPrice: this.localBasePrice(),
      })
      .pipe(
        finalize(() => this.isSubmitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.notificationService.success('Tiếp nhận sản phẩm mẫu vào đơn vị thành công.');
          this.adoptionComplete.emit({ productId: res.productId || templateId });
          this.close.emit();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi tiếp nhận sản phẩm mẫu:', err);
          this.errorMessage.set(
            err?.error?.message || err?.message || 'Không thể tiếp nhận sản phẩm mẫu. Vui lòng kiểm tra cấu hình.',
          );
        },
      });
  }

  onCancel(): void {
    this.close.emit();
  }
}
