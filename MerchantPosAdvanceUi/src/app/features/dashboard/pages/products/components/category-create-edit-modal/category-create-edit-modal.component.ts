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
import {
  FormBuilder,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import {
  Category,
  CategoryRequest,
} from '../../../../../../shared/interfaces/category.interface';
import { BusinessActivitiesService } from '../../../../../../core/services/merchants/bussines-activitites.service';
import { BusinessActivity } from '../../../../../../shared/interfaces/business-activities.interface';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';

@Component({
  selector: 'app-category-create-edit-modal',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, DialogModule],
  templateUrl: './category-create-edit-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryCreateEditModalComponent {
  private readonly fb = inject(FormBuilder);
  private readonly businessActivitiesService = inject(BusinessActivitiesService);
  private readonly categoryService = inject(CategoryService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);
  readonly storeContextService = inject(StoreContextService);

  // Inputs
  readonly isOpen = input<boolean>(false);
  readonly category = input<Category | null>(null);
  readonly allCategories = input<Category[]>([]);
  readonly isSubmitting = input<boolean>(false);

  // Outputs
  readonly cancel = output<void>();
  readonly confirm = output<CategoryRequest>();

  // State
  readonly form: FormGroup;
  readonly activities = signal<BusinessActivity[]>([]);
  readonly isLoadingActivities = signal<boolean>(false);
  readonly activitiesError = signal<string | null>(null);
  readonly parentCycleError = signal<string | null>(null);

  readonly isEditing = computed(() => !!this.category());
  readonly stores = computed(() => this.storeContextService.stores());
  readonly canSwitchStore = computed(() => this.storeContextService.canSwitchStore());
  readonly isMember = computed(() => this.storeContextService.isMember());

  // Filtered parent candidates (cannot pick itself)
  readonly parentCandidates = computed(() => {
    const current = this.category();
    const list = this.allCategories();
    if (!current) return list;
    return list.filter((c) => String(c.id) !== String(current.id));
  });

  constructor() {
    this.form = this.fb.group({
      name: ['', [Validators.required, Validators.minLength(2)]],
      code: [''],
      description: [''],
      activityCode: [''],
      status: ['ACTIVE', Validators.required],
      scopeType: ['MERCHANT', Validators.required],
      storeId: [''],
      parentCategoryId: [''],
    });

    // Cập nhật validator storeId khi scopeType thay đổi
    this.form
      .get('scopeType')
      ?.valueChanges.pipe(takeUntilDestroyed())
      .subscribe((scope) => {
        const storeIdCtrl = this.form.get('storeId');
        if (scope === 'STORE') {
          storeIdCtrl?.setValidators([Validators.required]);
          if (!storeIdCtrl?.value) {
            const defaultId =
              this.storeContextService.currentStoreId() ||
              this.stores()[0]?.storeId ||
              this.stores()[0]?.id ||
              '';
            storeIdCtrl?.setValue(defaultId);
          }
        } else {
          storeIdCtrl?.clearValidators();
          storeIdCtrl?.setValue('');
        }
        storeIdCtrl?.updateValueAndValidity();
      });

    // Kiểm tra vòng lặp phân cấp khi danh mục cha thay đổi
    this.form
      .get('parentCategoryId')
      ?.valueChanges.pipe(takeUntilDestroyed())
      .subscribe((targetParentId) => {
        this.validateParentHierarchy(targetParentId);
      });

    effect(() => {
      const open = this.isOpen();
      const currentCat = this.category();

      if (open) {
        untracked(() => {
          if (this.activities().length === 0 && !this.isLoadingActivities()) {
            this.loadActivities();
          }
          this.parentCycleError.set(null);
          this.populateForm(currentCat);
        });
      }
    });
  }

  private validateParentHierarchy(targetParentId: string | null): void {
    if (!targetParentId) {
      this.parentCycleError.set(null);
      return;
    }
    const currentCat = this.category();
    const isValid = this.categoryService.isValidParent(
      currentCat ? currentCat.id : null,
      targetParentId,
      this.allCategories(),
    );

    if (!isValid) {
      this.parentCycleError.set(
        'Không thể chọn danh mục này làm danh mục cha vì sẽ tạo vòng lặp phân cấp.',
      );
    } else {
      this.parentCycleError.set(null);
    }
  }

  loadActivities(): void {
    this.isLoadingActivities.set(true);
    this.activitiesError.set(null);

    this.businessActivitiesService
      .getActivities(0, 100)
      .pipe(
        finalize(() => this.isLoadingActivities.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (response) => {
          const list = response?.content || [];
          this.activities.set(list);
        },
        error: (err: unknown) => {
          this.logger.error('Lỗi khi tải danh sách hoạt động kinh doanh:', err);
          this.activitiesError.set('Không thể tải danh sách hoạt động kinh doanh.');
        },
      });
  }

  private populateForm(cat: Category | null): void {
    if (cat) {
      const isStore = cat.scope === 'STORE' || !!cat.storeId;
      this.form.reset({
        name: cat.name || '',
        code: cat.code || '',
        description: cat.description || '',
        activityCode: cat.activityCode || '',
        status: cat.status || 'ACTIVE',
        scopeType: isStore ? 'STORE' : 'MERCHANT',
        storeId: cat.storeId || '',
        parentCategoryId: cat.parentCategoryId ? String(cat.parentCategoryId) : '',
      });
      if (isStore) {
        this.form.get('storeId')?.setValidators([Validators.required]);
      } else {
        this.form.get('storeId')?.clearValidators();
      }
      this.form.get('storeId')?.updateValueAndValidity();
    } else {
      const isMerchantScope = this.storeContextService.isMerchantScope();
      const currentStoreId = this.storeContextService.currentStoreId();

      let initialScope: 'MERCHANT' | 'STORE';
      let initialStoreId = '';

      if (this.isMember()) {
        initialScope = 'STORE';
        initialStoreId = currentStoreId || '';
      } else {
        if (isMerchantScope) {
          initialScope = 'MERCHANT';
          initialStoreId = '';
        } else {
          initialScope = 'STORE';
          initialStoreId = currentStoreId || '';
        }
      }

      this.form.reset({
        name: '',
        code: '',
        activityCode: '',
        description: '',
        status: 'ACTIVE',
        scopeType: initialScope,
        storeId: initialStoreId,
        parentCategoryId: '',
      });

      if (initialScope === 'STORE') {
        this.form.get('storeId')?.setValidators([Validators.required]);
      } else {
        this.form.get('storeId')?.clearValidators();
      }
      this.form.get('storeId')?.updateValueAndValidity();
    }
  }

  getStoreName(storeId?: string): string {
    if (!storeId) return 'Tất cả chi nhánh';
    const found = this.stores().find((s) => (s.storeId || s.id) === storeId);
    return found?.storeName || found?.name || storeId;
  }

  onVisibleChange(visible: boolean): void {
    if (!visible) {
      this.cancel.emit();
    }
  }

  onCancel(): void {
    this.cancel.emit();
  }

  onSubmit(): void {
    if (this.form.invalid || this.parentCycleError()) {
      this.form.markAllAsTouched();
      return;
    }

    const val = this.form.value;
    const isStore = val.scopeType === 'STORE';
    const payload: CategoryRequest = {
      name: val.name.trim(),
      code: val.code?.trim() || null,
      description: val.description,
      activityCode: val.activityCode?.trim() || undefined,
      status: val.status || 'ACTIVE',
      scope: isStore ? 'STORE' : 'MERCHANT',
      storeId: isStore ? val.storeId || undefined : undefined,
      parentCategoryId: val.parentCategoryId ? val.parentCategoryId : null,
    };

    this.confirm.emit(payload);
  }
}
