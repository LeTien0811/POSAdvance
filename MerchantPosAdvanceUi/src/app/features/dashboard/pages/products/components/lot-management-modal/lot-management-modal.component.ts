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
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import {
  LotAllocationPreview,
  LotStatus,
  PickingPolicy,
  StockLot,
  StoreLotPriority,
} from '../../../../../../shared/interfaces/lot-management.interface';
import { LotService } from '../../../../../../core/services/products/lot.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';

@Component({
  selector: 'app-lot-management-modal',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    DialogModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
  ],
  templateUrl: './lot-management-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LotManagementModalComponent {
  private readonly lotService = inject(LotService);
  private readonly storeContextService = inject(StoreContextService);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);

  // Inputs & Outputs
  readonly isOpen = input<boolean>(false);
  readonly productId = input<string | null>(null);
  readonly productName = input<string>('Sản phẩm');
  readonly close = output<void>();

  // Active Tab: 'LOTS' | 'POLICY' | 'SIMULATION'
  readonly activeTab = signal<'LOTS' | 'POLICY' | 'SIMULATION'>('LOTS');

  // State signals
  readonly lots = signal<StockLot[]>([]);
  readonly priorities = signal<StoreLotPriority[]>([]);
  readonly isLoading = signal<boolean>(false);
  readonly isActionLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Filter & Search
  readonly selectedStatusFilter = signal<'ALL' | LotStatus>('ALL');

  // Status Change Dialog
  readonly isStatusModalOpen = signal<boolean>(false);
  readonly selectedLotForStatus = signal<StockLot | null>(null);
  readonly newTargetStatus = signal<LotStatus>('QUARANTINE');
  readonly statusChangeReason = signal<string>('');

  // Picking Policy Settings
  readonly currentPickingPolicy = signal<PickingPolicy>('FEFO');

  // Allocation Simulation
  readonly simulationQty = signal<number>(10);
  readonly simulationResult = signal<LotAllocationPreview | null>(null);
  readonly isSimulating = signal<boolean>(false);

  // Current Store Id
  readonly currentStoreId = computed(
    () => this.storeContextService.currentStoreId() || '',
  );

  constructor() {
    effect(() => {
      const open = this.isOpen();
      const prodId = this.productId();

      if (open && prodId) {
        untracked(() => {
          this.activeTab.set('LOTS');
          this.loadLots();
          this.loadPriorities();
        });
      }
    });
  }

  loadLots(): void {
    const prodId = this.productId();
    if (!prodId) return;

    this.isLoading.set(true);
    this.errorMessage.set(null);

    const statusParam =
      this.selectedStatusFilter() !== 'ALL'
        ? (this.selectedStatusFilter() as LotStatus)
        : undefined;

    this.lotService
      .getLots({
        productId: prodId,
        storeId: this.currentStoreId() || undefined,
        status: statusParam,
        size: 50,
      })
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (page) => this.lots.set(page.items),
        error: (err) => {
          this.logger.error('Lỗi khi tải danh sách lô hàng:', err);
          this.errorMessage.set('Không thể tải danh sách lô hàng.');
        },
      });
  }

  loadPriorities(): void {
    const prodId = this.productId();
    const storeId = this.currentStoreId();
    if (!prodId || !storeId) return;

    this.lotService
      .getLotPriorities({ storeId, productId: prodId })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (list) => {
          this.priorities.set(list);
          if (list.length > 0 && list[0].pickingPolicy) {
            this.currentPickingPolicy.set(list[0].pickingPolicy);
          }
        },
      });
  }

  onFilterStatus(status: 'ALL' | LotStatus): void {
    this.selectedStatusFilter.set(status);
    this.loadLots();
  }

  openStatusModal(lot: StockLot): void {
    this.selectedLotForStatus.set(lot);
    this.newTargetStatus.set('QUARANTINE');
    this.statusChangeReason.set('');
    this.isStatusModalOpen.set(true);
  }

  closeStatusModal(): void {
    this.isStatusModalOpen.set(false);
    this.selectedLotForStatus.set(null);
  }

  submitStatusChange(): void {
    const lot = this.selectedLotForStatus();
    if (!lot) return;

    this.isActionLoading.set(true);
    this.lotService
      .updateLotStatus({
        lotId: lot.id,
        newStatus: this.newTargetStatus(),
        reason: this.statusChangeReason().trim() || undefined,
      })
      .pipe(
        finalize(() => this.isActionLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.notificationService.success('Cập nhật trạng thái lô hàng thành công.');
          this.closeStatusModal();
          this.loadLots();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi cập nhật trạng thái lô hàng:', err);
          this.notificationService.error(
            err?.message || 'Không thể cập nhật trạng thái lô hàng.',
          );
        },
      });
  }

  runSimulation(): void {
    const prodId = this.productId();
    const storeId = this.currentStoreId();
    if (!prodId) return;

    this.isSimulating.set(true);
    this.errorMessage.set(null);
    this.lotService
      .previewAllocation({
        productId: prodId,
        storeId,
        requestedQty: this.simulationQty(),
        pickingPolicy: this.currentPickingPolicy(),
      })
      .pipe(
        finalize(() => this.isSimulating.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => {
          this.simulationResult.set(result);
          if (result.remainingShortageQty > 0) {
            this.notificationService.warn(
              result.notes || `Thiếu ${result.remainingShortageQty} sản phẩm trong các lô khả dụng theo chính sách ${result.pickingPolicy}.`,
            );
          }
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi mô phỏng phân bổ lô:', err);
          const errorMsg =
            err?.error?.message ||
            err?.message ||
            'Không thể thực hiện mô phỏng phân bổ lô từ máy chủ.';
          this.errorMessage.set(errorMsg);
          this.notificationService.error(errorMsg);
        },
      });
  }

  onCancel(): void {
    this.close.emit();
  }
}
