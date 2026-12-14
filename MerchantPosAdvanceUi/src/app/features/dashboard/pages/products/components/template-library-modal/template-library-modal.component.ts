import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  EventEmitter,
  Input,
  OnChanges,
  Output,
  SimpleChanges,
  inject,
  signal,
  computed,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { SkeletonModule } from 'primeng/skeleton';
import { TagModule } from 'primeng/tag';
import { MessageService } from 'primeng/api';
import { ProductOnboardingService } from '../../../../../../core/services/products/product-onboarding.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import {
  AdoptTemplateItemRequest,
  AdoptTemplatesRequest,
  TemplateWithPriceResponse,
} from '../../../../../../core/models/product-onboarding.model';

@Component({
  selector: 'app-template-library-modal',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    DialogModule,
    TableModule,
    ButtonModule,
    InputTextModule,
    SelectModule,
    SkeletonModule,
    TagModule,
  ],
  templateUrl: './template-library-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TemplateLibraryModalComponent implements OnChanges {
  private readonly authorization = inject(AuthorizationFacade);
  @Input() visible = false;
  @Output() visibleChange = new EventEmitter<boolean>();
  @Output() adopted = new EventEmitter<number>();
  @Output() templatesAdopted = new EventEmitter<number>();
  @Output() createManual = new EventEmitter<void>();
  @Output() close = new EventEmitter<void>();

  public readonly onboardingService = inject(ProductOnboardingService);
  public readonly categoryService = inject(CategoryService);
  private readonly messageService = inject(MessageService);

  searchQuery = signal<string>('');
  selectedCategoryId = signal<string>('');
  selectedTemplates = signal<TemplateWithPriceResponse[]>([]);
  isCustomizeMode = signal<boolean>(false);

  // Customization drafts: templateId -> { name, sku, customSalePrice }
  customDrafts = signal<Record<string, { name: string; sku: string; customSalePrice: number | null }>>({});

  hasSelected = computed(() => this.selectedTemplates().length > 0);
  selectedCount = computed(() => this.selectedTemplates().length);

  invalidPriceCount = computed(() => {
    return this.selectedTemplates().filter((t) => !t.hasSystemPrice && !this.customDrafts()[t.templateId]?.customSalePrice).length;
  });

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['visible'] && this.visible) {
      if (this.onboardingService.isBackendImplemented()) {
        this.loadTemplates();
      }
      if (this.authorization.can(PERMISSIONS.CATEGORY.CATALOG)) this.categoryService.fetchCategories({ view: this.authorization.context.currentStoreId() ? 'STORE' : 'FULL_VIEW', storeId: this.authorization.context.currentStoreId() ?? undefined }); else this.categoryService.clear();
      this.selectedTemplates.set([]);
      this.isCustomizeMode.set(false);
      this.customDrafts.set({});
    }
  }

  loadTemplates(): void {
    if (!this.onboardingService.isBackendImplemented()) {
      return;
    }
    this.onboardingService
      .fetchSuggestedTemplates(
        this.searchQuery(),
        this.selectedCategoryId() || undefined,
        0,
        50,
      )
      .subscribe();
  }

  onSearchChange(text: string): void {
    this.searchQuery.set(text);
    this.loadTemplates();
  }

  onCategoryChange(catId: string): void {
    this.selectedCategoryId.set(catId);
    this.loadTemplates();
  }

  onClose(): void {
    this.visible = false;
    this.visibleChange.emit(false);
    this.close.emit();
  }

  toggleCustomizeMode(): void {
    const next = !this.isCustomizeMode();
    this.isCustomizeMode.set(next);

    if (next) {
      // Initialize drafts for selected templates
      const drafts: Record<string, { name: string; sku: string; customSalePrice: number | null }> = { ...this.customDrafts() };
      for (const t of this.selectedTemplates()) {
        if (!drafts[t.templateId]) {
          drafts[t.templateId] = {
            name: t.name,
            sku: t.templateCode,
            customSalePrice: t.systemBaseSalePrice || null,
          };
        }
      }
      this.customDrafts.set(drafts);
    }
  }

  updateDraftField(templateId: string, field: 'name' | 'sku' | 'customSalePrice', value: any): void {
    this.customDrafts.update((curr) => {
      const existing = curr[templateId] || { name: '', sku: '', customSalePrice: null };
      return {
        ...curr,
        [templateId]: {
          ...existing,
          [field]: value,
        },
      };
    });
  }

  onConfirmAdoption(): void {
    if (!this.onboardingService.isBackendImplemented()) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Chưa hỗ trợ trên Backend',
        detail: 'Thư viện mẫu sản phẩm (/api/v1/catalog/product-onboarding/*) chưa được triển khai trên Backend.',
        life: 4000,
      });
      return;
    }
    const selected = this.selectedTemplates();
    if (selected.length === 0) {
      return;
    }

    // Check if any selected template has no price
    if (!this.isCustomizeMode()) {
      const withoutPrice = selected.filter((t) => !t.hasSystemPrice);
      if (withoutPrice.length > 0) {
        this.messageService.add({
          severity: 'warn',
          summary: 'Cần thiết lập giá',
          detail: `Có ${withoutPrice.length} mẫu sản phẩm chưa có giá hệ thống. Vui lòng bật "Tùy chỉnh trước khi tạo" để nhập giá.`,
          life: 4000,
        });
        return;
      }
    }

    const items: AdoptTemplateItemRequest[] = selected.map((t, idx) => {
      const draft = this.customDrafts()[t.templateId];
      const hasCustom = this.isCustomizeMode() && draft;

      if (hasCustom && draft.customSalePrice && draft.customSalePrice > 0) {
        return {
          clientItemId: `item-${idx + 1}-${Date.now()}`,
          templateId: t.templateId,
          priceMode: 'CUSTOM_PRICE',
          overrides: {
            name: draft.name?.trim() || t.name,
            sku: draft.sku?.trim() || t.templateCode,
            customSalePrice: Number(draft.customSalePrice),
          },
        };
      }

      return {
        clientItemId: `item-${idx + 1}-${Date.now()}`,
        templateId: t.templateId,
        expectedSystemPriceVersion: t.systemPriceVersion,
        priceMode: 'COPY_SYSTEM_PRICE',
        overrides: hasCustom
          ? {
              name: draft.name?.trim() || t.name,
              sku: draft.sku?.trim() || t.templateCode,
            }
          : undefined,
      };
    });

    const idempotencyKey = `adopt-${Date.now()}-${Math.random().toString(36).substring(2, 9)}`;
    const request: AdoptTemplatesRequest = {
      items,
      idempotencyKey,
    };

    this.onboardingService.adoptTemplates(request, idempotencyKey).subscribe({
      next: (res) => {
        this.messageService.add({
          severity: 'success',
          summary: 'Nhận mẫu thành công',
          detail: `Đã tạo thành công ${res.createdCount} sản phẩm và thiết lập giá bán cho ${res.priceInitializedCount} sản phẩm.`,
          life: 4000,
        });
        this.adopted.emit(res.createdCount);
        this.templatesAdopted.emit(res.createdCount);
        this.onClose();
      },
      error: (err) => {
        const errorMsg =
          err?.error?.message ||
          err?.message ||
          'Không thể khởi tạo sản phẩm từ mẫu. Vui lòng thử lại.';
        this.messageService.add({
          severity: 'error',
          summary: 'Lỗi khởi tạo',
          detail: errorMsg,
          life: 5000,
        });
      },
    });
  }

  onManualCreateClick(): void {
    this.onClose();
    this.createManual.emit();
  }
}

