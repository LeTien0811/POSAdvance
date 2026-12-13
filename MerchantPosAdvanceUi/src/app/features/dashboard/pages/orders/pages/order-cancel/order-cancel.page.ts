import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { SkeletonModule } from 'primeng/skeleton';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { SalesReturnModalComponent } from '../../components/sales-return-modal/sales-return-modal.component';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';

@Component({
  selector: 'app-order-cancel',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, SkeletonModule, SalesReturnModalComponent],
  templateUrl: './order-cancel.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class OrderCancelPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly orderService = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);

  readonly isPayosCallback = signal(false);
  readonly orderCodeSearch = signal('');
  readonly isSearching = signal(false);
  readonly isCancelling = signal(false);
  readonly selectedOrder = signal<OrderResponse | null>(null);
  readonly cancelReason = signal('Khách yêu cầu hủy đơn');
  readonly errorMessage = signal<string | null>(null);
  readonly successMessage = signal<string | null>(null);

  // Sales return modal state
  readonly isReturnModalOpen = signal(false);

  ngOnInit() {
    this.route.queryParams
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => {
        if (params['status'] === 'CANCELLED' || params['fromPayos']) {
          this.isPayosCallback.set(true);
        }
        if (params['orderCode']) {
          this.orderCodeSearch.set(params['orderCode']);
          this.searchOrder();
        }
      });
  }

  openReturnModal(): void {
    this.isReturnModalOpen.set(true);
  }

  closeReturnModal(): void {
    this.isReturnModalOpen.set(false);
  }

  searchOrder() {
    const code = this.orderCodeSearch().trim();
    if (!code) return;
    this.isSearching.set(true);
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.selectedOrder.set(null);

    // If looks like UUID
    if (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(code)) {
      this.orderService
        .getOrder(code)
        .pipe(
          finalize(() => this.isSearching.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (order) => this.selectedOrder.set(order),
          error: () =>
            this.errorMessage.set('Không tìm thấy đơn hàng với mã ID đã nhập.'),
        });
    } else {
      this.orderService
        .fetchOrders({ keyword: code, size: 5 })
        .pipe(
          finalize(() => this.isSearching.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (orders) => {
            const found =
              orders.find(
                (o) =>
                  o.orderCode?.toLowerCase() === code.toLowerCase() ||
                  o.id.toLowerCase() === code.toLowerCase(),
              ) || orders[0];
            if (found) {
              this.selectedOrder.set(found);
            } else {
              this.errorMessage.set('Không tìm thấy đơn hàng phù hợp với mã ' + code);
            }
          },
          error: () =>
            this.errorMessage.set('Lỗi khi tra cứu đơn hàng. Vui lòng thử lại.'),
        });
    }
  }

  submitCancel() {
    const order = this.selectedOrder();
    if (!order || this.isCancelling()) return;

    if (['CANCELLED', 'FAILED', 'EXPIRED'].includes(order.status)) {
      this.errorMessage.set('Đơn hàng này đã ở trạng thái ' + order.status + ', không thể hủy lại.');
      return;
    }

    this.isCancelling.set(true);
    this.errorMessage.set(null);
    this.successMessage.set(null);

    this.orderService
      .cancelOrder(order.id, this.cancelReason())
      .pipe(
        finalize(() => this.isCancelling.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.selectedOrder.set(updated);
          this.successMessage.set('Đã hủy đơn hàng ' + updated.orderCode + ' thành công.');
        },
        error: () => {
          this.errorMessage.set(
            'Không thể hủy đơn hàng từ hệ thống. Đơn hàng có thể đã hoàn tất hoặc không có quyền hủy.',
          );
        },
      });
  }

  resetSearch() {
    this.selectedOrder.set(null);
    this.orderCodeSearch.set('');
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.isPayosCallback.set(false);
  }
}
