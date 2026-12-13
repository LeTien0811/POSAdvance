import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { InventoryImportModalComponent } from '../../components/inventory-import-modal/inventory-import-modal.component';
import { InventoryDocumentDetailModalComponent } from '../inventory-list/components/inventory-document-detail-modal/inventory-document-detail-modal.component';
import {
  UnifiedStockDocumentDto,
  UnifiedStockDocumentDetailDto,
} from '../../../../../../shared/interfaces/inventory-management.interface';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';

@Component({
  selector: 'app-stock-receipt',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    SkeletonModule,
    HasPermissionDirective,
    InventoryImportModalComponent,
    InventoryDocumentDetailModalComponent,
  ],
  templateUrl: './stock-receipt.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockReceiptPage {
  get permissions() {
    return PERMISSIONS;
  }
  private readonly inventoryService = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly documents = signal<UnifiedStockDocumentDto[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);

  readonly event = signal<TableLazyLoadEvent>({
    first: 0,
    rows: 15,
    sortField: 'createdAt',
    sortOrder: -1,
  });

  readonly first = computed(() => this.event().first ?? 0);
  readonly pageSize = computed(() => this.event().rows ?? 15);
  private readonly refresh = signal(0);

  // Import Modal & Detail Modal state
  readonly isImportModalOpen = signal(false);
  readonly selectedDetail = signal<UnifiedStockDocumentDetailDto | null>(null);
  readonly isDetailLoading = signal(false);
  readonly isDetailOpen = signal(false);
  readonly actionInProgress = signal<string | null>(null);

  changeDraft(doc: UnifiedStockDocumentDto, action: 'post' | 'cancel') {
    if (doc.status !== 'DRAFT' || this.actionInProgress()) return;
    const label = action === 'post' ? 'ghi sổ' : 'hủy';
    if (!window.confirm(`Bạn có chắc muốn ${label} phiếu ${doc.documentNumber}?`)) return;
    this.actionInProgress.set(doc.id);
    const request = action === 'post' ? this.inventoryService.postReceipt(doc.id) : this.inventoryService.cancelReceipt(doc.id);
    request.pipe(finalize(() => this.actionInProgress.set(null)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.retry(),
      error: error => {
        this.errorMessage.set(error?.message || 'Không thể cập nhật phiếu. Hãy tải lại trạng thái trước khi thử lại.');
      },
    });
  }

  private readonly request = computed(() => {
    const q = PrimeTableAdapter.toPageQuery(this.event());
    const storeId = this.storeContext.currentStoreId();
    return {
      page: q.page,
      size: q.size,
      type: 'RECEIPT' as const,
      storeId: storeId ?? undefined,
      refresh: this.refresh(),
    };
  });

  constructor() {
    toObservable(this.request)
      .pipe(
        switchMap(({ refresh, ...params }) => {
          this.isLoading.set(true);
          this.errorMessage.set(null);
          return this.inventoryService.getUnifiedDocuments(params).pipe(
            catchError(() => {
              this.errorMessage.set('Không thể tải danh sách phiếu nhập kho. Vui lòng thử lại.');
              return of({ content: [], totalElements: 0 });
            }),
            finalize(() => this.isLoading.set(false)),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((res) => {
        if (res && Array.isArray(res.content)) {
          this.documents.set(res.content);
          this.totalRecords.set(Number(res.totalElements) || 0);
        } else {
          this.documents.set([]);
          this.totalRecords.set(0);
        }
      });
  }

  onLazyLoad(event: TableLazyLoadEvent) {
    this.event.set(event);
  }

  retry() {
    this.refresh.update((v) => v + 1);
  }

  openImportModal() {
    this.isImportModalOpen.set(true);
  }

  onImportSaved() {
    this.isImportModalOpen.set(false);
    this.retry();
  }

  viewDetail(doc: UnifiedStockDocumentDto) {
    this.isDetailOpen.set(true);
    this.isDetailLoading.set(true);
    this.selectedDetail.set(null);
    this.inventoryService
      .getDocumentDetails('RECEIPT', doc.id)
      .pipe(
        finalize(() => this.isDetailLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (detail) => this.selectedDetail.set(detail),
        error: () => {
          this.isDetailOpen.set(false);
          this.errorMessage.set('Không thể tải chi tiết phiếu nhập. Vui lòng thử lại.');
        },
      });
  }

  closeDetail() {
    this.isDetailOpen.set(false);
    this.selectedDetail.set(null);
  }
}
