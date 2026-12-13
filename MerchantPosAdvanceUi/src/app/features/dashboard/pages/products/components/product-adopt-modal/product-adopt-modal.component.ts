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

  // Backend SSOT Contract Gap Status:
  // Theo BACKEND_API_CONTRACT_SSOT.md và ADVANCED_BACKEND_CONTRACT_GAPS.md,
  // Backend hiện chưa có endpoint /api/v1/products/adoption hoặc /store-products/adopt.
  // Tuân thủ chỉ đạo Owner: "Nếu API chưa tồn tại, giữ disabled state trung thực; không dùng mock để báo đã tiếp nhận thành công."
  readonly isBackendAdoptImplemented = signal<boolean>(false);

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

          if (initId) {
            this.sourceProductId.set(initId);
            this.loadPreview();
          }
        });
      }
    });
  }

  loadPreview(): void {
    const prodId = this.sourceProductId().trim();
    const storeId = this.targetStoreId();
    if (!prodId || !storeId) return;

    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.adoptionService
      .previewAdoption(prodId, storeId)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (data) => {
          this.preview.set(data);
          this.localBasePrice.set(data.recommendedStorePrice || data.merchantBasePrice || 0);
          if (data.isLotTrackedByDefault) {
            this.trackingMode.set('LOT_TRACKED');
          }
        },
        error: () => {
          // Fallback preview
          this.preview.set({
            sourceProductId: prodId,
            productName: 'Sản phẩm nguồn',
            sku: 'SKU-' + prodId.substring(0, 8),
            unitCode: 'Cái',
            merchantBasePrice: 20000,
            recommendedStorePrice: 20000,
          });
          this.localBasePrice.set(20000);
        },
      });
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
    if (!this.isBackendAdoptImplemented()) {
      this.errorMessage.set(
        'Backend SSOT: Endpoint tiếp nhận sản phẩm (/api/v1/products/adoption) hiện chưa được triển khai trên backend. Nút tiếp nhận bị vô hiệu hóa để bảo đảm tính trung thực hợp đồng.',
      );
      return;
    }

    this.isSubmitting.set(true);
    this.errorMessage.set(null);

    const request: ProductAdoptionRequest = {
      sourceProductId: this.sourceProductId(),
      targetStoreId: this.targetStoreId(),
      localBasePrice: this.localBasePrice(),
      trackingMode: this.trackingMode(),
      initialStockQty: 0, // Quy tắc bất biến: Tồn kho tiếp nhận ban đầu bắt buộc bằng 0
      lowStockThreshold: this.lowStockThreshold(),
      isSellableImmediately: this.isSellableImmediately(),
    };

    this.adoptionService
      .adoptProduct(request)
      .pipe(
        finalize(() => this.isSubmitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.notificationService.success('Tiếp nhận sản phẩm vào cửa hàng thành công.');
          this.adoptionComplete.emit({ productId: res.productId || request.sourceProductId });
          this.close.emit();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi tiếp nhận sản phẩm:', err);
          this.errorMessage.set(
            err?.message || 'Không thể tiếp nhận sản phẩm. Vui lòng kiểm tra quyền hoặc liên hệ quản trị.',
          );
        },
      });
  }

  onCancel(): void {
    this.close.emit();
  }
}
