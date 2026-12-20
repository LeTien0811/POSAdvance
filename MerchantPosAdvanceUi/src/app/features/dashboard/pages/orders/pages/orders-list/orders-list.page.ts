import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { policyForRoute } from '../../../../../../layouts/dashboard_layout/models/dashboard.navigation';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, finalize, of, switchMap } from 'rxjs';
import {
  badgeClasses,
  decomposeOrderLifecycle,
  StatusBadge,
} from '../../../../../../shared/utils/order-status-presentation';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';

@Component({
  selector: 'app-orders-list', standalone: true,
  imports: [HasPermissionDirective, CommonModule, FormsModule, RouterModule, TableModule],
  templateUrl: './orders-list.page.html', styleUrl: './orders-list.page.css', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class OrdersListPage {
  readonly posPolicy = policyForRoute('/dashboard/orders/create');
  readonly authorization = inject(AuthorizationFacade);
  readonly orderService = inject(OrderService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  keyword = '';
  selectedStatus = '';
  selectedMethod = '';
  from = '';
  to = '';
  readonly validation = signal<string | null>(null);
  private readonly filters = signal<Record<string, string>>({});
  readonly sortField = signal('createdAt');
  readonly sortOrder = signal(-1);
  readonly isLoading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly event = signal<TableLazyLoadEvent>({ first: 0, rows: 20, sortField: 'createdAt', sortOrder: -1 });
  readonly filteredOrders = this.orderService.orders;
  readonly first = computed(() => this.event().first ?? 0);
  readonly pageSize = computed(() => this.event().rows ?? 20);
  readonly badgeClass = badgeClasses;
  readonly lifecycleOf = listOrderLifecycle;
  readonly paymentMethodOf = listPaymentMethod;
  readonly statusOptions = [
    { value: 'DRAFT', label: 'Bản nháp' },
    { value: 'PENDING', label: 'Chờ xử lý (cũ)' },
    { value: 'PENDING_PAYMENT', label: 'Chờ xác nhận thanh toán' },
    { value: 'AWAITING_PAYMENT', label: 'Chờ thanh toán' },
    { value: 'PAID', label: 'Đã ghi nhận tiền' },
    { value: 'FULFILLED', label: 'Đã xuất hàng' },
    { value: 'COMPLETED', label: 'Hoàn thành' },
    { value: 'CANCELLED', label: 'Đã hủy' },
    { value: 'FAILED', label: 'Thất bại' },
    { value: 'EXPIRED', label: 'Hết hạn' },
  ] as const;
  readonly methodOptions = ['CASH', 'MANUAL_TRANSFER', 'BANK_TRANSFER', 'TRANSFER', 'CARD', 'DEBT'] as const;
  readonly storeName = computed(() => new Map(this.storeContext.stores().map(store => [store.storeId, store.storeName])));
  private readonly refresh = signal(0);
  private readonly request = computed(() => {
    const storeId = this.storeContext.currentStoreId();
    const ready = this.authorization.ready();
    const hasDirectory = this.authorization.can(PERMISSIONS.ORDER.DIRECTORY);
    const hasOwnRead = this.authorization.can(PERMISSIONS.ORDER.READ_OWN);
    return {
      ready, hasDirectory, hasOwnRead, page: Math.floor(this.first() / this.pageSize()), size: this.pageSize(),
      sort: `${this.sortField()},${this.sortOrder() === 1 ? 'asc' : 'desc'}`,
      ...this.filters(), view: storeId ? 'STORE' : 'MERCHANT', storeId: storeId ?? undefined, refresh: this.refresh(),
    };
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
      const { view, storeId, ...orderFilters } = params;
      const source$ = hasDirectory
        ? this.orderService.fetchOrders(params)
        : this.orderService.fetchOwnOrders(orderFilters);
      return source$.pipe(
        catchError(() => { this.errorMessage.set('Không thể tải đơn hàng. Vui lòng thử lại.'); return of([]); }),
        finalize(() => this.isLoading.set(false)),
      );
    }), takeUntilDestroyed(this.destroyRef)).subscribe();
  }
  onLazyLoad(event: TableLazyLoadEvent): void {
    const field = event.sortField;
    const sort = typeof field === 'string' && ['createdAt', 'orderCode', 'totalAmount', 'status'].includes(field)
      ? field : this.sortField();
    const order = event.sortOrder === 1 || event.sortOrder === -1 ? event.sortOrder : this.sortOrder();
    this.sortField.set(sort);
    this.sortOrder.set(order);
    this.event.set({ first: event.first ?? 0, rows: event.rows ?? this.pageSize() });
  }

  applyFilters(): void {
    if (this.from && this.to && this.from > this.to) {
      this.validation.set('Từ ngày không được sau Đến ngày.');
      return;
    }
    this.validation.set(null);
    this.event.update(event => ({ ...event, first: 0 }));
    this.filters.set({
      ...(this.keyword.trim() ? { keyword: this.keyword.trim() } : {}),
      ...(this.selectedStatus ? { status: this.selectedStatus } : {}),
      ...(this.selectedMethod ? { paymentMethod: this.selectedMethod } : {}),
      // Core nhận LocalDateTime và dùng khoảng bao gồm cả hai mốc.
      ...(this.from ? { fromTime: `${this.from}T00:00:00` } : {}),
      ...(this.to ? { toTime: `${this.to}T23:59:59.999999` } : {}),
    });
  }

  resetFilters(): void {
    this.keyword = '';
    this.selectedStatus = '';
    this.selectedMethod = '';
    this.from = '';
    this.to = '';
    this.applyFilters();
  }
  retry() { this.refresh.update(v => v + 1); }
}

/** Danh sách chỉ có phương thức đầu; không có phân bổ hoặc bằng chứng thu theo từng phần. */
export function listPaymentMethod(method?: string | null): string {
  switch (method) {
    case 'CASH': return 'Tiền mặt';
    case 'MANUAL_TRANSFER':
    case 'BANK_TRANSFER':
    case 'TRANSFER': return 'Chuyển khoản';
    case 'PAYOS': return 'PayOS';
    case 'CASSO': return 'Casso';
    case 'DEBT': return 'Ghi nợ';
    case 'CARD': return 'Thẻ';
    default: return 'Chưa xác định';
  }
}

export function listOrderLifecycle(order: OrderResponse) {
  const base = decomposeOrderLifecycle(order)!;
  let payment: StatusBadge;
  if (order.status === 'COMPLETED' && order.totalAmount === 0) {
    payment = { code: 'ZERO_TOTAL', label: 'Không phát sinh khoản thu', tone: 'neutral' };
  } else if (order.paymentMethod === 'DEBT' && ['COMPLETED', 'FULFILLED', 'PAID'].includes(order.status)) {
    payment = { code: 'DEBT_HISTORY', label: 'Có ghi nợ', tone: 'info' };
  } else if (order.status === 'PAID') {
    payment = { code: 'PAID', label: 'Đã ghi nhận thanh toán', tone: 'success' };
  } else if (order.status === 'COMPLETED' || order.status === 'FULFILLED') {
    payment = { code: 'CHECK_ALLOCATIONS', label: 'Chưa có chi tiết thu tiền', tone: 'neutral' };
  } else if (['PENDING', 'PENDING_PAYMENT', 'AWAITING_PAYMENT'].includes(order.status)) {
    payment = { code: 'UNPAID', label: 'Chờ thanh toán', tone: 'warning' };
  } else {
    payment = { code: 'NO_PAYMENT_EVIDENCE', label: 'Chưa có thông tin thu tiền', tone: 'neutral' };
  }
  const known = ['DRAFT', 'PENDING', 'PENDING_PAYMENT', 'AWAITING_PAYMENT', 'PAID', 'FULFILLED', 'COMPLETED',
    'CANCELLED', 'FAILED', 'EXPIRED'].includes(order.status);
  return {
    ...base,
    order: known ? base.order : { code: 'UNKNOWN', label: 'Chưa xác định', tone: 'neutral' as const },
    payment,
  };
}
