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
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { InventoryDocumentDetailModalComponent } from '../inventory-list/components/inventory-document-detail-modal/inventory-document-detail-modal.component';
import { StockTransferCreateModalComponent } from '../../components/stock-transfer-create-modal/stock-transfer-create-modal.component';
import {
  UnifiedStockDocumentDto,
  UnifiedStockDocumentDetailDto,
  StockTransferResponse,
} from '../../../../../../shared/interfaces/inventory-management.interface';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';

@Component({
  selector: 'app-stock-transfer',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    SkeletonModule,
    InventoryDocumentDetailModalComponent,
    StockTransferCreateModalComponent,
  ],
  templateUrl: './stock-transfer.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockTransferPage {
  get permissions() {
    return PERMISSIONS;
  }
  private readonly inventoryService = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  readonly authorization = inject(AuthorizationFacade);
  private readonly destroyRef = inject(DestroyRef);

  readonly documents = signal<UnifiedStockDocumentDto[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);

  // Thao tac Dispatch / Receive / Cancel
  readonly actionSubmittingId = signal<string | null>(null);
  readonly actionMessage = signal<string | null>(null);
  readonly actionError = signal<string | null>(null);

  readonly event = signal<TableLazyLoadEvent>({
    first: 0,
    rows: 15,
    sortField: 'createdAt',
    sortOrder: -1,
  });

  readonly first = computed(() => this.event().first ?? 0);
  readonly pageSize = computed(() => this.event().rows ?? 15);
  private readonly refresh = signal(0);

  // Detail Modal state
  readonly selectedDetail = signal<UnifiedStockDocumentDetailDto | null>(null);
  readonly isDetailLoading = signal(false);
  readonly isDetailOpen = signal(false);

  // Create Modal state
  readonly isCreateModalOpen = signal(false);

  // Loc phieu theo phan quyen Store (READ) phia client de toi uu trai nghiem;
  // Bao mat du lieu phan quyen thuc te do backend truy van findReadableTransfers dam bao.
  readonly visibleDocuments = computed(() =>
    this.documents().filter((doc) => this.canView(doc)),
  );

  private readonly request = computed(() => {
    const q = PrimeTableAdapter.toPageQuery(this.event());
    const storeId = this.storeContext.currentStoreId();
    return {
      page: q.page,
      size: q.size,
      type: 'TRANSFER' as const,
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
              this.errorMessage.set(
                'Không thể tải danh sách phiếu xuất chuyển kho. Vui lòng thử lại.',
              );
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

  // Kiem tra quyen xem phieu (chi danh cho Store co quyen INVENTORY.OVERVIEW hop le)
  canView(doc: UnifiedStockDocumentDto): boolean {
    if (!this.authorization.ready()) return false;

    const currentStore = this.storeContext.currentStoreId();
    if (currentStore) {
      const isRelated = doc.storeId === currentStore || doc.targetStoreId === currentStore;
      if (!isRelated) return false;
      return this.authorization.canAtStore(PERMISSIONS.INVENTORY.OVERVIEW, currentStore);
    }

    const hasFromAccess =
      this.authorization.hasStoreAccess(doc.storeId) &&
      this.authorization.canAtStore(PERMISSIONS.INVENTORY.OVERVIEW, doc.storeId);
    const hasToAccess =
      !!doc.targetStoreId &&
      this.authorization.hasStoreAccess(doc.targetStoreId) &&
      this.authorization.canAtStore(PERMISSIONS.INVENTORY.OVERVIEW, doc.targetStoreId);

    return hasFromAccess || hasToAccess;
  }

  // Kiem tra quyen tao phieu chuyen (STOCK_TRANSFER_MANAGEMENT tai Store nguon)
  canCreateTransfer(): { allowed: boolean; reason: string } {
    if (!this.authorization.ready()) {
      return { allowed: false, reason: 'Hệ thống đang xác thực quyền truy cập' };
    }
    const currentStoreId = this.storeContext.currentStoreId();
    if (!currentStoreId) {
      return {
        allowed: false,
        reason: 'Vui lòng chọn chi nhánh làm việc để tạo phiếu điều chuyển',
      };
    }
    const hasPerm = this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_MANAGEMENT,
      currentStoreId,
    );
    if (!hasPerm) {
      return {
        allowed: false,
        reason:
          'Bạn không có quyền tạo phiếu điều chuyển tại chi nhánh này (yêu cầu STOCK_TRANSFER_MANAGEMENT)',
      };
    }
    return { allowed: true, reason: 'Tạo phiếu điều chuyển hàng hóa' };
  }

  // Kiem tra quyen xuat kho (STOCK_TRANSFER_DISPATCH tai kho nguon)
  canDispatch(doc: UnifiedStockDocumentDto): { allowed: boolean; reason: string } {
    if (doc.status !== 'DRAFT' && doc.status !== 'PENDING') {
      return {
        allowed: false,
        reason: 'Chỉ có thể xuất kho cho phiếu ở trạng thái DRAFT hoặc PENDING',
      };
    }
    const currentStoreId = this.storeContext.currentStoreId();
    if (currentStoreId && currentStoreId !== doc.storeId) {
      return {
        allowed: false,
        reason: `Chỉ có thể xuất hàng tại chi nhánh xuất (${doc.storeName || doc.storeId}). Vui lòng chuyển sang chi nhánh xuất.`,
      };
    }
    const hasPerm = this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_DISPATCH,
      doc.storeId,
    );
    if (!hasPerm) {
      return {
        allowed: false,
        reason: `Bạn không có quyền xuất kho tại chi nhánh ${doc.storeName || doc.storeId} (yêu cầu STOCK_TRANSFER_DISPATCH)`,
      };
    }
    return { allowed: true, reason: 'Xuất kho hàng hóa điều chuyển' };
  }

  // Kiem tra quyen nhan hang (STOCK_TRANSFER_RECEIVING tai kho dich)
  canReceive(doc: UnifiedStockDocumentDto): { allowed: boolean; reason: string } {
    if (doc.status !== 'IN_TRANSIT' && doc.status !== 'DISPATCH') {
      return {
        allowed: false,
        reason: 'Chỉ có thể nhận hàng cho phiếu ở trạng thái IN_TRANSIT',
      };
    }
    if (!doc.targetStoreId) {
      return {
        allowed: false,
        reason: 'Phiếu chưa có chi nhánh đích xác định',
      };
    }
    const currentStoreId = this.storeContext.currentStoreId();
    if (currentStoreId && currentStoreId !== doc.targetStoreId) {
      return {
        allowed: false,
        reason: `Chỉ có thể nhận hàng tại chi nhánh đích (${doc.targetStoreName || doc.targetStoreId}). Vui lòng chuyển sang chi nhánh nhận.`,
      };
    }
    const hasPerm = this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_RECEIVING,
      doc.targetStoreId,
    );
    if (!hasPerm) {
      return {
        allowed: false,
        reason: `Bạn không có quyền nhận hàng tại chi nhánh đích ${doc.targetStoreName || doc.targetStoreId} (yêu cầu STOCK_TRANSFER_RECEIVING)`,
      };
    }
    return { allowed: true, reason: 'Xác nhận nhập kho hàng điều chuyển' };
  }

  // Kiem tra quyen huy phieu nhap (STOCK_TRANSFER_MANAGEMENT tai kho nguon)
  canCancelDraft(doc: UnifiedStockDocumentDto): { allowed: boolean; reason: string } {
    if (doc.status !== 'DRAFT' && doc.status !== 'PENDING') {
      return {
        allowed: false,
        reason: 'Chỉ áp dụng hủy nháp cho phiếu ở trạng thái DRAFT hoặc PENDING',
      };
    }
    const currentStoreId = this.storeContext.currentStoreId();
    if (currentStoreId && currentStoreId !== doc.storeId) {
      return {
        allowed: false,
        reason: `Chỉ có thể hủy phiếu nháp tại chi nhánh xuất (${doc.storeName || doc.storeId}). Vui lòng chuyển sang chi nhánh xuất.`,
      };
    }
    const hasPerm = this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_MANAGEMENT,
      doc.storeId,
    );
    if (!hasPerm) {
      return {
        allowed: false,
        reason: `Bạn không có quyền hủy phiếu tại chi nhánh ${doc.storeName || doc.storeId} (yêu cầu STOCK_TRANSFER_MANAGEMENT)`,
      };
    }
    return { allowed: true, reason: 'Hủy phiếu điều chuyển nháp' };
  }

  // Kiem tra quyen huy phieu dang van chuyen (STOCK_TRANSFER_REVERSAL tai kho nguon)
  canCancelInTransit(doc: UnifiedStockDocumentDto): { allowed: boolean; reason: string } {
    if (doc.status !== 'IN_TRANSIT' && doc.status !== 'DISPATCH') {
      return {
        allowed: false,
        reason: 'Chỉ áp dụng cho phiếu đang vận chuyển (IN_TRANSIT)',
      };
    }
    const isAuthorized = this.authorization.canAtStore(
      PERMISSIONS.STOCK.TRANSFER_REVERSAL,
      doc.storeId,
    );
    if (!isAuthorized) {
      return {
        allowed: false,
        reason:
          'Yêu cầu capability STOCK_TRANSFER_REVERSAL tại chi nhánh xuất để hủy phiếu đang vận chuyển',
      };
    }
    return { allowed: true, reason: 'Hủy phiếu đang vận chuyển và hoàn tồn kho xuất' };
  }

  onLazyLoad(event: TableLazyLoadEvent) {
    this.event.set(event);
  }

  retry() {
    this.refresh.update((v) => v + 1);
  }

  openCreateModal() {
    this.isCreateModalOpen.set(true);
  }

  closeCreateModal() {
    this.isCreateModalOpen.set(false);
  }

  onTransferCreated(created: StockTransferResponse) {
    this.isCreateModalOpen.set(false);
    this.actionMessage.set(`Đã tạo thành công phiếu chuyển kho ${created.transferNo}`);
    this.retry();
  }

  dispatchTransfer(doc: UnifiedStockDocumentDto) {
    if (this.actionSubmittingId()) return;
    const check = this.canDispatch(doc);
    if (!check.allowed) {
      this.actionError.set(check.reason);
      return;
    }

    this.actionSubmittingId.set(doc.id);
    this.actionError.set(null);
    this.actionMessage.set(null);

    this.inventoryService
      .dispatchStockTransfer(doc.id)
      .pipe(
        finalize(() => this.actionSubmittingId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.actionMessage.set(`Đã xuất kho điều chuyển phiếu ${doc.documentNumber} thành công.`);
          this.retry();
        },
        error: (err) => {
          this.actionError.set(
            err?.error?.message ||
              err?.error ||
              `Không thể xuất kho phiếu ${doc.documentNumber}. Kiểm tra tồn kho kho xuất.`,
          );
        },
      });
  }

  receiveTransfer(doc: UnifiedStockDocumentDto) {
    if (this.actionSubmittingId()) return;
    const check = this.canReceive(doc);
    if (!check.allowed) {
      this.actionError.set(check.reason);
      return;
    }

    this.actionSubmittingId.set(doc.id);
    this.actionError.set(null);
    this.actionMessage.set(null);

    this.inventoryService
      .receiveStockTransfer(doc.id)
      .pipe(
        finalize(() => this.actionSubmittingId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.actionMessage.set(`Đã nhập nhận hàng thành công cho phiếu ${doc.documentNumber}.`);
          this.retry();
        },
        error: (err) => {
          this.actionError.set(
            err?.error?.message ||
              err?.error ||
              `Không thể nhận hàng cho phiếu ${doc.documentNumber}.`,
          );
        },
      });
  }

  cancelTransfer(doc: UnifiedStockDocumentDto) {
    if (this.actionSubmittingId()) return;
    const isDraft = doc.status === 'DRAFT' || doc.status === 'PENDING';
    const check = isDraft ? this.canCancelDraft(doc) : this.canCancelInTransit(doc);
    if (!check.allowed) {
      this.actionError.set(check.reason);
      return;
    }

    this.actionSubmittingId.set(doc.id);
    this.actionError.set(null);
    this.actionMessage.set(null);

    this.inventoryService
      .cancelStockTransfer(doc.id)
      .pipe(
        finalize(() => this.actionSubmittingId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.actionMessage.set(`Đã hủy phiếu điều chuyển ${doc.documentNumber}.`);
          this.retry();
        },
        error: (err) => {
          this.actionError.set(
            err?.error?.message ||
              err?.error ||
              `Không thể hủy phiếu ${doc.documentNumber}.`,
          );
        },
      });
  }

  viewDetail(doc: UnifiedStockDocumentDto) {
    this.isDetailOpen.set(true);
    this.isDetailLoading.set(true);
    this.selectedDetail.set(null);
    this.inventoryService
      .getDocumentDetails('TRANSFER', doc.id)
      .pipe(
        finalize(() => this.isDetailLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (detail) => this.selectedDetail.set(detail),
        error: () => {
          this.selectedDetail.set({
            id: doc.id,
            documentType: 'TRANSFER',
            documentNumber: doc.documentNumber,
            storeId: doc.storeId,
            storeName: doc.storeName,
            targetStoreId: doc.targetStoreId,
            targetStoreName: doc.targetStoreName,
            status: doc.status,
            totalItems: doc.totalItems,
            totalQuantity: doc.totalQuantity,
            totalAmount: doc.totalAmount,
            reason: doc.reason,
            createdByMembershipId: doc.createdByMembershipId,
            createdByName: doc.createdByName,
            createdAt: doc.createdAt,
            items: [],
          });
        },
      });
  }

  closeDetail() {
    this.isDetailOpen.set(false);
    this.selectedDetail.set(null);
  }
}
