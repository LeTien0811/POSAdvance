import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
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
import { DrawerModule } from 'primeng/drawer';
import { PaginatorModule, PaginatorState } from 'primeng/paginator';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';
import {
  badgeClasses,
  decomposeOrderLifecycle,
} from '../../../../../../shared/utils/order-status-presentation';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';

@Component({
  selector: 'app-orders-list', standalone: true,
  imports: [HasPermissionDirective, CommonModule, FormsModule, RouterModule, SearchBarComponent, TableModule, SkeletonModule, DrawerModule, PaginatorModule],
  templateUrl: './orders-list.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class OrdersListPage {
  readonly posPolicy = policyForRoute('/dashboard/orders/create');
  readonly authorization = inject(AuthorizationFacade);
  readonly orderService = inject(OrderService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly searchQuery = signal('');
  readonly statusFilter = signal('');
  readonly showMobileFilterDrawer = signal(false);
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly event = signal<TableLazyLoadEvent>({ first: 0, rows: 20, sortField: 'createdAt', sortOrder: -1 });
  readonly selectedFilter = computed(() => this.statusFilter() || 'ALL');
  readonly filteredOrders = this.orderService.orders;
  readonly first = computed(() => this.event().first ?? 0);
  readonly pageSize = computed(() => this.event().rows ?? 20);
  readonly badgeClass = badgeClasses;
  readonly lifecycleOf = decomposeOrderLifecycle;
  readonly statusOptions = [
    { value: 'ALL', label: 'Tất cả đơn hàng' },
    { value: 'AWAITING_PAYMENT', label: 'Chờ thanh toán' },
    { value: 'PAID', label: 'Đã ghi nhận tiền' },
    { value: 'FULFILLED', label: 'Đã xuất hàng' },
    { value: 'COMPLETED', label: 'Hoàn thành' },
    { value: 'CANCELLED', label: 'Đã hủy' },
  ] as const;
  private readonly refresh = signal(0);
  private readonly request = computed(() => {
    const q = PrimeTableAdapter.toPageQuery(this.event());
    const storeId = this.storeContext.currentStoreId();
    const ready = this.authorization.ready();
    const hasDirectory = this.authorization.can(PERMISSIONS.ORDER.DIRECTORY);
    const hasOwnRead =
      this.authorization.can(PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN) ||
      this.authorization.can(PERMISSIONS.ORDER.POS_OPERATION);
    return { ready, hasDirectory, hasOwnRead, page: q.page, size: q.size,
      sort: `${q.sortField ?? 'createdAt'},${q.sortOrder ?? 'desc'}`,
      keyword: this.searchQuery() || undefined, status: this.statusFilter() || undefined,
      view: storeId ? 'STORE' : 'MERCHANT', storeId: storeId ?? undefined, refresh: this.refresh() };
  });
  constructor() {
    toObservable(this.request).pipe(switchMap(({ ready, hasDirectory, hasOwnRead, refresh, ...params }) => {
      if (!ready) {
        this.orderService.clear();
        return of([]);
      }
      if (!hasDirectory && (!hasOwnRead || !params.storeId)) {
        this.orderService.clear();
        this.errorMessage.set('Tài khoản chưa được cấp quyền xem đơn hàng.');
        return of([]);
      }
      this.isLoading.set(true); this.errorMessage.set(null);
      const source$ = hasDirectory
        ? this.orderService.fetchOrders(params)
        : this.orderService.fetchOwnOrders({
            page: params.page, size: params.size, sort: params.sort,
            keyword: params.keyword, status: params.status,
          });
      return source$.pipe(
        catchError(() => { this.errorMessage.set('Không thể tải đơn hàng. Vui lòng thử lại.'); return of([]); }),
        finalize(() => this.isLoading.set(false)),
      );
    }), takeUntilDestroyed(this.destroyRef)).subscribe();
  }
  onLazyLoad(event: TableLazyLoadEvent) { this.event.set(event); }
  onMobilePage(e: PaginatorState) {
    this.event.update(ev => ({ ...ev, first: e.first ?? 0, rows: e.rows ?? 20 }));
  }
  onSearch(query: string) { this.event.update(e => ({ ...e, first: 0 })); this.searchQuery.set(query.trim()); }
  onFilterChange(status: string) {
    this.event.update(e => ({ ...e, first: 0 }));
    this.statusFilter.set(status === 'ALL' ? '' : status);
    this.showMobileFilterDrawer.set(false);
  }
  trackOrder(_index: number, item: OrderResponse): string { return item.id; }
  retry() { this.refresh.update(v => v + 1); }
}
