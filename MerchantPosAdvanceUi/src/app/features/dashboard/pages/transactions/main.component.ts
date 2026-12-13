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
import { DialogModule } from 'primeng/dialog';
import { ButtonModule } from 'primeng/button';
import { SearchBarComponent } from '../../../../shared/components/search-bar/search-bar.component';
import { FinanceManagementService } from '../../../../core/services/finance/finance-management.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import {
  PaymentTransactionDto,
  PaymentTransactionDetailDto,
} from '../../../../shared/interfaces/finance-management.interface';
import { PrimeTableAdapter } from '../../../../shared/utils/prime-table.adapter';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';

@Component({
  selector: 'app-transactions',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    SkeletonModule,
    DialogModule,
    ButtonModule,
    SearchBarComponent,
  ],
  templateUrl: './main.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class Transactions {
  private readonly financeService = inject(FinanceManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly transactions = signal<PaymentTransactionDto[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);

  readonly searchQuery = signal('');
  readonly statusFilter = signal('ALL');
  readonly methodFilter = signal('ALL');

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
  readonly selectedDetail = signal<PaymentTransactionDetailDto | null>(null);
  readonly isDetailLoading = signal(false);
  readonly isDetailOpen = signal(false);

  private readonly request = computed(() => {
    const q = PrimeTableAdapter.toPageQuery(this.event());
    const storeId = this.storeContext.currentStoreId();
    return {
      page: q.page,
      size: q.size,
      sortBy: q.sortField ?? 'createdAt',
      sortDirection: q.sortOrder === 'asc' ? 'asc' : 'desc',
      search: this.searchQuery() || undefined,
      status: this.statusFilter() === 'ALL' ? undefined : this.statusFilter(),
      paymentMethod: this.methodFilter() === 'ALL' ? undefined : this.methodFilter(),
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
          return this.financeService.getPayments(params).pipe(
            catchError(() => {
              this.errorMessage.set(
                'Không thể tải lịch sử giao dịch POS. Vui lòng thử lại sau.',
              );
              return of({ content: [], totalElements: 0, totalPages: 0 });
            }),
            finalize(() => this.isLoading.set(false)),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((res) => {
        if (res && Array.isArray(res.content)) {
          this.transactions.set(res.content);
          this.totalRecords.set(Number(res.totalElements) || 0);
        } else {
          this.transactions.set([]);
          this.totalRecords.set(0);
        }
      });
  }

  onLazyLoad(event: TableLazyLoadEvent) {
    this.event.set(event);
  }

  onSearch(query: string) {
    this.event.update((e) => ({ ...e, first: 0 }));
    this.searchQuery.set(query.trim());
  }

  onStatusChange(status: string) {
    this.event.update((e) => ({ ...e, first: 0 }));
    this.statusFilter.set(status);
  }

  onMethodChange(method: string) {
    this.event.update((e) => ({ ...e, first: 0 }));
    this.methodFilter.set(method);
  }

  retry() {
    this.refresh.update((v) => v + 1);
  }

  viewDetail(item: PaymentTransactionDto) {
    this.isDetailOpen.set(true);
    this.isDetailLoading.set(true);
    this.selectedDetail.set(null);
    this.financeService
      .getPaymentDetail(item.id)
      .pipe(
        finalize(() => this.isDetailLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (detail) => this.selectedDetail.set(detail),
        error: () => {
          // Fallback to row data if detail endpoint fails
          this.selectedDetail.set({
            id: item.id,
            merchantId: '',
            storeId: item.storeId,
            storeName: item.storeName,
            storeAddress: null,
            orderId: item.orderId,
            orderCode: item.orderCode,
            orderStatus: item.orderStatus,
            orderTotalAmount: item.orderTotalAmount,
            orderCreatedAt: null,
            payosOrderCode: item.payosOrderCode,
            grossAmount: item.grossAmount,
            refundAmount: item.refundAmount,
            netAmount: item.netAmount,
            paymentMethod: item.paymentMethod,
            status: item.status,
            reconciliationStatus: item.reconciliationStatus,
            reconciliationNote: '',
            bankCode: null,
            bankAccountNumberMasked: null,
            bankAccountName: null,
            createdAt: item.createdAt,
            paidAt: item.paidAt,
          });
        },
      });
  }

  closeDetail() {
    this.isDetailOpen.set(false);
    this.selectedDetail.set(null);
  }
}
