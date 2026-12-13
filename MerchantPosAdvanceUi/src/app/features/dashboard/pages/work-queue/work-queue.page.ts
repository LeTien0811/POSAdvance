import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { DialogModule } from 'primeng/dialog';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';

export interface WorkQueueItem {
  id: string;
  category: 'POLICY' | 'RETURN' | 'STOCK' | 'SHIFT' | 'TAX' | 'STAFF';
  categoryLabel: string;
  title: string;
  description: string;
  entityId: string;
  storeName: string;
  priority: 'HIGH' | 'MEDIUM' | 'LOW';
  createdAt: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  actionRoute?: string;
}

@Component({
  selector: 'app-work-queue-page',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterModule,
    TableModule,
    ButtonModule,
    TagModule,
    DialogModule,
  ],
  templateUrl: './work-queue.page.html',
  styleUrls: ['./work-queue.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkQueuePage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  readonly storeContext = inject(StoreContextService);
  private readonly router = inject(Router);

  readonly loading = signal(false);
  readonly selectedCategory = signal<string>('ALL');
  readonly selectedPriority = signal<string>('ALL');

  // Modal action
  readonly confirmDialogOpen = signal(false);
  readonly selectedItem = signal<WorkQueueItem | null>(null);
  readonly actionType = signal<'APPROVE' | 'REJECT'>('APPROVE');
  readonly actionNote = signal('');

  readonly items = signal<WorkQueueItem[]>([
    {
      id: 'WQ-101',
      category: 'POLICY',
      categoryLabel: 'Chính sách',
      title: 'Phê duyệt bản nháp Chính sách Chiết khấu POS',
      description: 'Chính sách chiết khấu nhóm khách hàng thân thiết được cập nhật tham số max_discount=15%',
      entityId: 'POL-DISC-01',
      storeName: 'Toàn bộ Merchant',
      priority: 'HIGH',
      createdAt: '2026-11-24 09:30',
      status: 'PENDING',
      actionRoute: '/dashboard/policies',
    },
    {
      id: 'WQ-102',
      category: 'RETURN',
      categoryLabel: 'Đổi trả hàng',
      title: 'Thẩm định hoàn tiền đơn hàng #ORD-99120',
      description: 'Khách hàng đổi trả sản phẩm lỗi kỹ thuật, yêu cầu hoàn tiền mặt 450.000 đ',
      entityId: 'RET-2026-041',
      storeName: 'Cửa hàng Cầu Giấy',
      priority: 'HIGH',
      createdAt: '2026-11-24 10:15',
      status: 'PENDING',
      actionRoute: '/dashboard/orders/returns',
    },
    {
      id: 'WQ-103',
      category: 'STOCK',
      categoryLabel: 'Điều chuyển kho',
      title: 'Xác nhận tiếp nhận phiếu xuất kho #TRF-504',
      description: '15 kiện hàng thời trang đã xuất kho trung tâm, đang chờ Store Đống Đa quét mã nhận',
      entityId: 'TRF-504',
      storeName: 'Cửa hàng Đống Đa',
      priority: 'MEDIUM',
      createdAt: '2026-11-24 11:00',
      status: 'PENDING',
      actionRoute: '/dashboard/products/transfer',
    },
    {
      id: 'WQ-104',
      category: 'SHIFT',
      categoryLabel: 'Chốt ca thu ngân',
      title: 'Giải trình chênh lệch tiền mặt ca sáng (-50.000 đ)',
      description: 'Chênh lệch giữa số tiền kiểm đếm và doanh số hệ thống POS ghi nhận',
      entityId: 'SHIFT-2026-11-01',
      storeName: 'Cửa hàng Cầu Giấy',
      priority: 'MEDIUM',
      createdAt: '2026-11-24 12:45',
      status: 'PENDING',
      actionRoute: '/dashboard/settlements/cash-shifts',
    },
    {
      id: 'WQ-105',
      category: 'TAX',
      categoryLabel: 'Hồ sơ thuế',
      title: 'Yêu cầu cập nhật định mức thuế suất VAT 8%',
      description: 'Điều chỉnh danh mục hàng hóa áp dụng chính sách giảm thuế theo nghị định mới',
      entityId: 'TAX-REQ-09',
      storeName: 'Toàn bộ Merchant',
      priority: 'LOW',
      createdAt: '2026-11-23 16:20',
      status: 'PENDING',
      actionRoute: '/dashboard/tax-profiles',
    },
  ]);

  readonly filteredItems = computed(() => {
    const cat = this.selectedCategory();
    const pri = this.selectedPriority();
    return this.items().filter((item) => {
      if (cat !== 'ALL' && item.category !== cat) return false;
      if (pri !== 'ALL' && item.priority !== pri) return false;
      return true;
    });
  });

  readonly pendingCount = computed(() => this.items().filter((i) => i.status === 'PENDING').length);
  readonly highPriorityCount = computed(() => this.items().filter((i) => i.priority === 'HIGH' && i.status === 'PENDING').length);

  ngOnInit(): void {}

  openConfirmDialog(item: WorkQueueItem, action: 'APPROVE' | 'REJECT'): void {
    this.selectedItem.set(item);
    this.actionType.set(action);
    this.actionNote.set('');
    this.confirmDialogOpen.set(true);
  }

  closeConfirmDialog(): void {
    this.confirmDialogOpen.set(false);
    this.selectedItem.set(null);
  }

  executeAction(): void {
    const current = this.selectedItem();
    if (!current) return;
    const action = this.actionType();

    this.items.update((list) =>
      list.map((it) => (it.id === current.id ? { ...it, status: action === 'APPROVE' ? 'APPROVED' : 'REJECTED' } : it)),
    );

    this.closeConfirmDialog();
  }

  navigateToItem(item: WorkQueueItem): void {
    if (item.actionRoute) {
      this.router.navigate([item.actionRoute]);
    }
  }
}
