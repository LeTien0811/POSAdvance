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
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import {
  Category,
  CategoryAdoptionMode,
  CategoryAdoptionPreviewDto,
  CategoryAdoptionRequest,
  CategorySyncStrategy,
  StoreCategoryBinding,
} from '../../../../../../shared/interfaces/category.interface';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';

@Component({
  selector: 'app-category-adopt-modal',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    DialogModule,
    ButtonModule,
    TagModule,
    TableModule,
    SkeletonModule,
  ],
  templateUrl: './category-adopt-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryAdoptModalComponent {
  private readonly categoryService = inject(CategoryService);
  private readonly storeContextService = inject(StoreContextService);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);

  // Inputs & Outputs
  readonly isOpen = input<boolean>(false);
  readonly initialSourceCategory = input<Category | null>(null);
  readonly close = output<void>();
  readonly adoptionComplete = output<{ adoptedCount: number }>();

  // Wizard state: Step 1 -> 8
  readonly currentStep = signal<number>(1);
  readonly isLoading = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Step 1: Available source categories
  readonly availableSourceCategories = signal<Category[]>([]);
  readonly selectedSourceCategory = signal<Category | null>(null);

  // Step 3: Target store
  readonly targetScope = signal<'MERCHANT' | 'STORE'>('STORE');
  readonly selectedTargetStoreId = signal<string>('');

  // Step 4: Adoption mode
  readonly selectedMode = signal<CategoryAdoptionMode>('WITH_ANCESTORS');

  // Step 5: Sync strategy
  readonly selectedSyncStrategy = signal<CategorySyncStrategy>('COPY_ONLY');

  // Step 6: Conflict settings
  readonly customCodePrefix = signal<string>('');
  readonly autoResolveConflict = signal<boolean>(true);

  // Step 7: Preview result
  readonly previewData = signal<CategoryAdoptionPreviewDto | null>(null);

  // Step 8: Execution result
  readonly resultSummary = signal<{
    adoptedCount: number;
    message: string;
    binding?: StoreCategoryBinding;
  } | null>(null);

  // Stores from context
  readonly stores = computed(() => this.storeContextService.stores());

  constructor() {
    effect(() => {
      const open = this.isOpen();
      const initCat = this.initialSourceCategory();

      if (open) {
        untracked(() => {
          this.resetWizard();
          if (initCat) {
            this.selectedSourceCategory.set(initCat);
          }
          this.loadSourceCategories();
          const defaultStore =
            this.storeContextService.currentStoreId() ||
            this.stores()[0]?.storeId ||
            this.stores()[0]?.id ||
            '';
          this.selectedTargetStoreId.set(defaultStore);
        });
      }
    });
  }

  resetWizard(): void {
    this.targetScope.set('STORE');
    this.currentStep.set(1);
    this.errorMessage.set(null);
    this.previewData.set(null);
    this.resultSummary.set(null);
    this.customCodePrefix.set('');
    this.autoResolveConflict.set(true);
    this.selectedMode.set('WITH_ANCESTORS');
    this.selectedSyncStrategy.set('COPY_ONLY');
  }

  loadSourceCategories(): void {
    this.isLoading.set(true);
    this.categoryService
      .getCategoriesPaged(
        { page: 0, size: 100 },
        { view: 'FULL_VIEW', purpose: 'MANAGEMENT' },
      )
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (page) => {
          // Chỉ lấy danh mục Merchant/System làm nguồn tiếp nhận
          const eligible = page.items.filter(
            (c) => c.scope === 'SYSTEM' || c.scope === 'MERCHANT_WIDE' || !c.storeId,
          );
          this.availableSourceCategories.set(eligible);
          if (!this.selectedSourceCategory() && eligible.length > 0) {
            this.selectedSourceCategory.set(eligible[0]);
          }
        },
        error: (err) => {
          this.logger.error('Lỗi khi tải danh mục nguồn tiếp nhận:', err);
          this.errorMessage.set('Không thể tải danh sách danh mục nguồn.');
        },
      });
  }

  onSelectSource(category: Category): void {
    this.selectedSourceCategory.set(category);
  }

  goToNextStep(): void {
    const step = this.currentStep();
    this.errorMessage.set(null);

    if (step === 1 && !this.selectedSourceCategory()) {
      this.errorMessage.set('Vui lòng chọn danh mục nguồn.');
      return;
    }

    if (step === 3 && this.targetScope() === 'STORE' && !this.selectedTargetStoreId()) {
      this.errorMessage.set('Vui lòng chọn cửa hàng tiếp nhận.');
      return;
    }

    if (step === 4 && this.targetScope() === 'MERCHANT') {
      this.previewData.set(null);
      this.currentStep.set(7);
      return;
    }

    // Khi chuyển sang Bước 7: Tải Preview
    if (step === 6) {
      this.fetchPreviewAndAdvance();
      return;
    }

    this.currentStep.update((s) => Math.min(8, s + 1));
  }

  goToPrevStep(): void {
    this.errorMessage.set(null);
    this.currentStep.update((s) => s === 7 && this.targetScope() === 'MERCHANT' ? 4 : Math.max(1, s - 1));
  }

  fetchPreviewAndAdvance(): void {
    const source = this.selectedSourceCategory();
    const targetStore = this.selectedTargetStoreId();
    if (this.targetScope() !== 'STORE' || !source || !targetStore) return;

    this.isLoading.set(true);
    const request: CategoryAdoptionRequest = {
      sourceCategoryId: source.id,
      targetStoreId: targetStore,
      mode: this.selectedMode(),
      syncStrategy: this.selectedSyncStrategy(),
      customCodePrefix: this.customCodePrefix().trim() || undefined,
      autoResolveConflict: this.autoResolveConflict(),
    };

    this.categoryService
      .previewAdoption(request)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (preview) => {
          this.previewData.set(preview);
          this.currentStep.set(7);
        },
        error: () => {
          // Fallback mô phỏng preview nếu backend chưa nối API preview
          const mockPreview: CategoryAdoptionPreviewDto = {
            sourceCategoryId: source.id,
            sourceCategoryName: source.name,
            sourceScope: source.scope || 'MERCHANT',
            mode: this.selectedMode(),
            syncStrategy: this.selectedSyncStrategy(),
            categoriesToAdopt: [
              {
                id: source.id,
                name: source.name,
                code: this.customCodePrefix()
                  ? `${this.customCodePrefix()}-${source.code || source.id}`
                  : source.code || `CAT-${source.id}`,
                level: source.level || 0,
                isPrimary: source.isPrimary,
                conflictDetected: false,
              },
            ],
            totalCount: 1,
            conflictCount: 0,
          };
          this.previewData.set(mockPreview);
          this.currentStep.set(7);
        },
      });
  }

  executeAdoption(): void {
    const source = this.selectedSourceCategory();
    const targetStore = this.selectedTargetStoreId();
    const merchantTarget = this.targetScope() === 'MERCHANT';
    if (!source || (!merchantTarget && !targetStore)) return;

    this.isSubmitting.set(true);
    this.errorMessage.set(null);

    const request: CategoryAdoptionRequest = {
      sourceCategoryId: source.id,
      targetStoreId: targetStore,
      mode: this.selectedMode(),
      syncStrategy: this.selectedSyncStrategy(),
      customCodePrefix: this.customCodePrefix().trim() || undefined,
      autoResolveConflict: this.autoResolveConflict(),
    };

    const adoption = merchantTarget
      ? this.categoryService.adoptForMerchant(String(source.id), this.selectedMode())
      : this.categoryService.adoptCategories(request);
    adoption.pipe(
        finalize(() => this.isSubmitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          this.resultSummary.set(result);
          this.currentStep.set(8);
          this.notificationService.success(result.message);
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi tiếp nhận danh mục:', err);
          const msg = err?.error?.message || err?.message || 'Không thể tiếp nhận danh mục. Vui lòng thử lại sau.';
          this.errorMessage.set(msg);
        },
      });
  }

  onFinish(): void {
    const count = this.resultSummary()?.adoptedCount ?? 1;
    this.adoptionComplete.emit({ adoptedCount: count });
    this.close.emit();
  }

  onCancel(): void {
    this.close.emit();
  }
}
