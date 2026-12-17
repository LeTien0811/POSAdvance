import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, effect, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { PosService } from '../../../../../../core/services/orders/pos.service';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { OrderReceiptComponent } from '../../components/order-receipt/order-receipt.component';
import {
  badgeClasses,
  decomposeOrderLifecycle,
} from '../../../../../../shared/utils/order-status-presentation';

@Component({
  selector: 'app-order-detail', standalone: true,
  imports: [HasPermissionDirective, CommonModule, RouterModule, TableModule, SkeletonModule, OrderReceiptComponent],
  templateUrl: './order-detail.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderDetailPage {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  private readonly orders = inject(OrderService);
  private readonly pos = inject(PosService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);
  readonly order = signal<OrderResponse | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly lifecycle = computed(() => decomposeOrderLifecycle(this.order()));
  readonly badgeClass = badgeClasses;
  readonly isOwnOrder = computed(() => {
    const ord = this.order();
    const subjectId = this.authorization.subjectId();
    return !!ord?.cashierKeycloakUserId && !!subjectId && ord.cashierKeycloakUserId === subjectId;
  });
  // Xác nhận thanh toán: quyền rộng ORDER_PAYMENT_CONFIRM (CASH/MANUAL_TRANSFER) hoặc
  // thu ngân ORDER_PAYMENT_CONFIRM_OWN chỉ đơn của mình + CASH; không dùng PAYMENT_OPERATION.
  readonly canConfirm = computed(() => {
    const ord = this.order();
    if (!ord || ord.status !== 'AWAITING_PAYMENT') return false;
    const pm = ord.paymentMethod ?? '';
    if (this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM)) {
      return ['CASH', 'MANUAL_TRANSFER'].includes(pm);
    }
    return (
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) &&
      this.isOwnOrder() &&
      pm === 'CASH'
    );
  });
  readonly canCancel = computed(() => this.authorization.can(this.permissions.ORDER.CANCELLATION) && ['DRAFT', 'PENDING', 'PENDING_PAYMENT', 'AWAITING_PAYMENT'].includes(this.order()?.status ?? ''));
  private readonly currentId = signal(this.route.snapshot.paramMap.get('id') ?? '');
  private request?: Subscription;
  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(params => this.currentId.set(params.get('id') ?? ''));
    effect(() => {
      const id = this.currentId(); this.authorization.context.currentStoreId();
      const ready = this.authorization.ready();
      untracked(() => {
        this.request?.unsubscribe(); this.loading.set(false); this.order.set(null);
        if (ready && id) this.load(id);
      });
    });
  }
  load(id = this.currentId()) {
    if (!id || this.loading()) return;
    this.loading.set(true); this.error.set(null); this.order.set(null);
    const hasDirectory = this.authorization.can(this.permissions.ORDER.DIRECTORY);
    const hasOwnRead = !!this.authorization.context.currentStoreId() && (
      this.authorization.can(this.permissions.ORDER.PAYMENT_CONFIRM_OWN) ||
      this.authorization.can(this.permissions.ORDER.POS_OPERATION));
    if (!hasDirectory && !hasOwnRead) {
      this.loading.set(false); this.error.set("Tài khoản chưa được cấp quyền xem đơn hàng."); return;
    }
    const source$ = hasDirectory
      ? this.orders.getOrder(id)
      : this.orders.getOwnOrder(id);
    this.request = source$.pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: order => this.update(order), error: () => this.error.set('Không thể tải chi tiết đơn. Kiểm tra quyền truy cập và thử lại.'),
    });
  }
  private update(order: OrderResponse) {
    const storeId = this.authorization.context.currentStoreId();
    if (storeId && order.storeId !== storeId) {
      this.order.set(null); this.error.set('Đơn hàng thuộc cửa hàng khác. Chọn đúng cửa hàng để xem và thao tác.'); return;
    }
    this.order.set(order);
    if (this.pos.attempt()?.order?.id === order.id) this.pos.recordOrder(order);
  }
  confirm() {
    if (this.canConfirm()) this.action('confirm');
  }
  cancel() {
    if (!this.authorization.can(this.permissions.ORDER.CANCELLATION)) return; if (this.canCancel()) this.action('cancel'); }
  private action(action: 'confirm' | 'cancel') {
    const order = this.order();
    if (!order || this.loading()) return;
    this.loading.set(true); this.error.set(null);
    const request = action === 'confirm' ? this.orders.confirmDirectPayment(order.id, order.paymentMethod) : this.orders.cancelOrder(order.id, 'Cancelled from order detail');
    this.request = request.pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => this.update(updated),
      error: () => this.error.set('Chưa xác định được kết quả thao tác. Tải lại trạng thái đơn trước khi thử tiếp. Backend kiểm tra quyền và trạng thái.'),
    });
  }
}
