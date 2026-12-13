import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { policyForRoute } from '../../../../../../layouts/dashboard_layout/models/dashboard.navigation';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';

@Component({
  selector: 'app-orders-list', standalone: true,
  imports: [HasPermissionDirective, CommonModule, FormsModule, RouterModule, SearchBarComponent, TableModule, SkeletonModule],
  templateUrl: './orders-list.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class OrdersListPage {
  readonly posPolicy = policyForRoute('/dashboard/orders/create');
  readonly orderService = inject(OrderService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly searchQuery = signal('');
  readonly statusFilter = signal('');
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly event = signal<TableLazyLoadEvent>({ first: 0, rows: 20, sortField: 'createdAt', sortOrder: -1 });
  readonly selectedFilter = computed(() => this.statusFilter() || 'ALL');
  readonly filteredOrders = this.orderService.orders;
  readonly first = computed(() => this.event().first ?? 0);
  readonly pageSize = computed(() => this.event().rows ?? 20);
  private readonly refresh = signal(0);
  private readonly request = computed(() => {
    const q = PrimeTableAdapter.toPageQuery(this.event());
    const storeId = this.storeContext.currentStoreId();
    return { page: q.page, size: q.size, sort: `${q.sortField ?? 'createdAt'},${q.sortOrder ?? 'desc'}`,
      keyword: this.searchQuery() || undefined, status: this.statusFilter() || undefined,
      view: storeId ? 'STORE' : 'MERCHANT', storeId: storeId ?? undefined, refresh: this.refresh() };
  });
  constructor() {
    toObservable(this.request).pipe(switchMap(({ refresh, ...params }) => {
      this.isLoading.set(true); this.errorMessage.set(null);
      return this.orderService.fetchOrders(params).pipe(
        catchError(() => { this.errorMessage.set('Không thể tải đơn hàng. Vui lòng thử lại.'); return of([]); }),
        finalize(() => this.isLoading.set(false)),
      );
    }), takeUntilDestroyed(this.destroyRef)).subscribe();
  }
  onLazyLoad(event: TableLazyLoadEvent) { this.event.set(event); }
  onSearch(query: string) { this.event.update(e => ({ ...e, first: 0 })); this.searchQuery.set(query.trim()); }
  onFilterChange(status: string) { this.event.update(e => ({ ...e, first: 0 })); this.statusFilter.set(status === 'ALL' ? '' : status); }
  retry() { this.refresh.update(v => v + 1); }
}
