import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  FormsModule,
  ReactiveFormsModule,
  FormBuilder,
  FormGroup,
  Validators,
} from '@angular/forms';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { NgIcon } from '@ng-icons/core';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import {
  StoreManagementService,
  StoreItem,
  StoreStatus,
  CreateStoreRequest,
  UpdateStoreRequest,
} from '../../../../../../core/services/merchants/store-management.service';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';

@Component({
  selector: 'app-store-list-page',
  standalone: true,
  imports: [HasPermissionDirective, 
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
    NgIcon,
    SearchBarComponent,
  ],
  templateUrl: './store-list.page.html',
  styleUrls: ['./store-list.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StoreListPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  private readonly storeService = inject(StoreManagementService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly logger = inject(NGXLogger);

  // Data signals
  readonly stores = signal<StoreItem[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly pageSize = signal<number>(10);
  readonly isLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);
  readonly statusError = signal<string | null>(null);

  // Filters
  readonly searchQuery = signal<string>('');
  readonly selectedFilter = signal<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL');

  // Modal tạo / chỉnh sửa cửa hàng
  readonly showCreateModal = signal<boolean>(false);
  readonly editingStore = signal<StoreItem | null>(null);
  readonly isSubmitting = signal<boolean>(false);
  readonly formError = signal<string | null>(null);
  createStoreForm!: FormGroup;

  // Cache lazy load event để trigger query khi filter/search thay đổi
  private lastLazyEvent: TableLazyLoadEvent | null = null;

  // Inline metrics strip
  readonly activeCount = computed(
    () => this.stores().filter((s) => s.status === 'ACTIVE').length,
  );
  readonly inactiveCount = computed(
    () => this.stores().filter((s) => s.status === 'INACTIVE').length,
  );

  ngOnInit(): void {
    this.initForm();
  }

  private initForm(): void {
    this.createStoreForm = this.fb.group({
      name: ['', [Validators.required, Validators.minLength(3)]],
      code: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9\-_]+$/)]],
      storeType: ['Cửa hàng Bán lẻ & F&B', Validators.required],
      address: ['', [Validators.required, Validators.minLength(5)]],
      phone: ['', [Validators.required, Validators.pattern(/^\d{10}$/)]],
      timeZoneId: ['Asia/Ho_Chi_Minh'],
      receiptHeader: [''],
      receiptFooter: [''],
    });
  }

  /**
   * Xử lý sự kiện Lazy Load phát ra từ PrimeNG p-table
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    this.lastLazyEvent = event;
    this.loadData(event);
  }

  /**
   * Tải dữ liệu phân trang từ backend qua PrimeTableAdapter
   */
  loadData(event?: TableLazyLoadEvent | null): void {
    const lazyEvent = event || this.lastLazyEvent || { first: 0, rows: this.pageSize() };
    this.lastLazyEvent = lazyEvent;

    const canManageLifecycle = this.authorization.canAccess(this.actions.STORE_CHANGE_STATUS);
    if (this.selectedFilter() === 'INACTIVE' && !canManageLifecycle) this.selectedFilter.set('ALL');
    const customFilters =
      this.selectedFilter() !== 'ALL' ? { status: this.selectedFilter() } : undefined;

    const query = PrimeTableAdapter.toPageQuery(
      lazyEvent,
      this.searchQuery(),
      customFilters,
    );

    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.storeService
      .getStoresPaged(query, this.selectedFilter() !== 'ACTIVE' && canManageLifecycle)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (pageResult) => {
          this.stores.set(pageResult.items);
          this.totalRecords.set(pageResult.totalElements);
        },
        error: (err: unknown) => {
          this.logger.error('Lỗi khi tải danh sách cửa hàng từ backend:', err);
          this.errorMessage.set(
            'Không thể kết nối đến máy chủ quản lý điểm bán. Vui lòng thử lại sau ít phút.',
          );
        },
      });
  }

  onSearch(query: string): void {
    this.searchQuery.set(query);
    // Đặt lại trang đầu khi tìm kiếm
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  onFilterChange(status: 'ALL' | 'ACTIVE' | 'INACTIVE'): void {
    this.selectedFilter.set(status);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  openCreateModal(): void {
    if (!this.authorization.canAccess(this.actions.STORE_CREATE)) return;
    this.editingStore.set(null);
    this.formError.set(null);
    this.createStoreForm.get('code')?.enable();
    this.createStoreForm.reset({
      storeType: 'Cửa hàng Bán lẻ & F&B',
      timeZoneId: 'Asia/Ho_Chi_Minh',
    });
    this.showCreateModal.set(true);
  }

  openEditModal(store: StoreItem): void {
    if (!this.authorization.canAccess(this.actions.STORE_UPDATE)) return;
    this.formError.set(null);
    this.storeService.getStoreById(store.storeId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: detail => this.showEditForm(detail),
      error: () => this.errorMessage.set('Không thể tải thông tin cửa hàng để chỉnh sửa.'),
    });
  }

  private showEditForm(store: StoreItem): void {
    this.editingStore.set(store);
    this.formError.set(null);
    this.createStoreForm.get('code')?.disable();
    this.createStoreForm.reset({
      name: store.name || store.storeName || '',
      code: '',
      storeType: store.storeType || 'Cửa hàng Bán lẻ & F&B',
      address: store.address || store.storeAddress || '',
      phone: store.phone || store.storePhone || '',
      timeZoneId: store.timeZoneId || '',
      receiptHeader: store.receiptHeader || '',
      receiptFooter: store.receiptFooter || '',
    });
    this.showCreateModal.set(true);
  }

  closeCreateModal(): void {
    this.showCreateModal.set(false);
    this.editingStore.set(null);
    this.createStoreForm.get('code')?.enable();
  }

  submitCreateStore(): void {
    const editing = this.editingStore();
    const requiredAction = editing ? this.actions.STORE_UPDATE : this.actions.STORE_CREATE;
    if (!this.authorization.canAccess(requiredAction)) return;
    if (this.createStoreForm.invalid) {
      this.createStoreForm.markAllAsTouched();
      return;
    }

    this.formError.set(null);
    this.isSubmitting.set(true);
    const formVal = this.createStoreForm.getRawValue();

    if (editing) {
      const storeId = editing.storeId || editing.id || '';
      const updatePayload: UpdateStoreRequest = {
        storeName: formVal.name,
        storeAddress: formVal.address,
        storePhone: formVal.phone,
        storeType: formVal.storeType,
        name: formVal.name,
        address: formVal.address,
        phone: formVal.phone,
        timeZoneId: formVal.timeZoneId || undefined,
        receiptHeader: formVal.receiptHeader || '',
        receiptFooter: formVal.receiptFooter || '',
      };

      this.storeService
        .updateStore(storeId, updatePayload)
        .pipe(
          finalize(() => this.isSubmitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.closeCreateModal();
            this.loadData();
          },
          error: (err: any) => {
            this.logger.error('Lỗi khi cập nhật cửa hàng:', err);
            this.formError.set(err?.error?.message || 'Không thể cập nhật thông tin điểm bán. Vui lòng kiểm tra lại.');
          },
        });
      return;
    }

    const payload: CreateStoreRequest = {
      storeCode: formVal.code.toUpperCase(),
      storeName: formVal.name,
      storeAddress: formVal.address,
      storePhone: formVal.phone,
      storeType: formVal.storeType,
      name: formVal.name,
      code: formVal.code.toUpperCase(),
      address: formVal.address,
      phone: formVal.phone,
      timeZoneId: formVal.timeZoneId || 'Asia/Ho_Chi_Minh',
      receiptHeader: formVal.receiptHeader || '',
      receiptFooter: formVal.receiptFooter || '',
    };

    this.storeService
      .createStore(payload)
      .pipe(
        finalize(() => this.isSubmitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.closeCreateModal();
          this.loadData();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi tạo mới cửa hàng:', err);
          this.formError.set(err?.error?.message || 'Không thể tạo mới điểm bán. Vui lòng kiểm tra lại thông tin.');
        },
      });
  }

  toggleStatus(store: StoreItem): void {
    if (!this.authorization.canAccess(this.actions.STORE_CHANGE_STATUS)) return;
    this.statusError.set(null);
    const storeId = store.storeId || store.id || '';
    const nextStatus: StoreStatus = store.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.storeService
      .toggleStoreStatus(storeId, nextStatus)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.updateStoreStatusLocally(storeId, nextStatus);
        },
        error: (err: unknown) => {
          this.logger.error('Lỗi khi đổi trạng thái cửa hàng:', err);
          const status = (err as {status?: number} | null)?.status;
          this.statusError.set(status === 403
            ? 'Bạn không có quyền đổi trạng thái Điểm kinh doanh này.'
            : status === 409
              ? 'Chưa thể đổi trạng thái. Hãy tải lại danh sách và kiểm tra điều kiện của Điểm kinh doanh.'
              : 'Không đổi được trạng thái Điểm kinh doanh. Vui lòng thử lại.');
        },
      });
  }

  private updateStoreStatusLocally(id: string, status: StoreStatus): void {
    this.stores.update((list) =>
      list.map((s) => (s.id === id || s.storeId === id ? { ...s, status } : s)),
    );
  }
}
