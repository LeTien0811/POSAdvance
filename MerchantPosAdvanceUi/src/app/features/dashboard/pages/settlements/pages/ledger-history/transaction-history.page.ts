import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { Component, OnInit, inject, signal, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subject, Subscription } from 'rxjs';
import { debounceTime, finalize } from 'rxjs/operators';
import { MessageService } from 'primeng/api';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';

import { LedgerService } from '../../../../../../core/services/finance/ledger.service';
import { FinanceManagementService } from '../../../../../../core/services/finance/finance-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  PaymentTransactionDto,
  PaymentTransactionDetailDto,
} from '../../../../../../shared/interfaces/finance-management.interface';

@Component({
  selector: 'app-transaction-history',
  standalone: true,
  imports: [HasPermissionDirective,
    CommonModule,
    FormsModule,
    TableModule,
    InputTextModule,
    SelectModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
  ],
  providers: [MessageService],
  templateUrl: './transaction-history.page.html',
  host: { class: 'block h-full' },
})
export class TransactionHistoryPage implements OnInit, OnDestroy {
  get actions() { return ACTION_POLICIES; }
  public readonly ledgerService = inject(LedgerService);
  public readonly financeService = inject(FinanceManagementService);
  public readonly storeContextService = inject(StoreContextService);
  private readonly messageService = inject(MessageService);

  // State
  loading = signal<boolean>(true);
  detailLoading = signal<boolean>(false);
  showDetailDialog = signal<boolean>(false);
  selectedTxDetail = signal<PaymentTransactionDetailDto | null>(null);

  // Filter State
  searchQuery = signal<string>('');
  selectedMethod = signal<string | null>(null);
  selectedStatus = signal<string | null>(null);
  selectedStoreId = signal<string | null>(null);

  // Pagination State
  currentPage = signal<number>(0);
  pageSize = signal<number>(10);

  paymentMethods = [
    { label: 'Tất cả phương thức', value: null },
    { label: 'Tiền mặt', value: 'CASH' },
    { label: 'VietQR / PayOS', value: 'PAYOS_QR' },
    { label: 'VietQR', value: 'VIETQR' },
    { label: 'Quẹt thẻ POS', value: 'CREDIT_CARD' },
    { label: 'Chuyển khoản thủ công', value: 'MANUAL_TRANSFER' },
  ];

  paymentStatuses = [
    { label: 'Tất cả trạng thái', value: null },
    { label: 'Thành công (SUCCESS)', value: 'SUCCESS' },
    { label: 'Đang xử lý (PENDING)', value: 'PENDING' },
    { label: 'Thất bại (FAILED)', value: 'FAILED' },
  ];

  // Debounce Subject
  private readonly searchSubject = new Subject<string>();
  private readonly subscription = new Subscription();

  ngOnInit() {
    // If user is restricted to a store, auto-bind store filter
    const currentStore = this.storeContextService.currentStoreId();
    if (this.storeContextService.isMember() && currentStore) {
      this.selectedStoreId.set(currentStore);
    }

    this.fetchTransactions();

    this.subscription.add(
      this.searchSubject.pipe(debounceTime(400)).subscribe((query) => {
        this.searchQuery.set(query);
        this.currentPage.set(0);
        this.fetchTransactions();
      }),
    );
  }

  ngOnDestroy() {
    this.subscription.unsubscribe();
  }

  onSearchChange(event: Event) {
    const input = event.target as HTMLInputElement;
    this.searchSubject.next(input.value);
  }

  onFilterChange() {
    this.currentPage.set(0);
    this.fetchTransactions();
  }

  onLazyLoad(event: TableLazyLoadEvent) {
    const page =
      event.first !== undefined && event.rows !== undefined && event.rows > 0
        ? Math.floor(event.first / event.rows)
        : 0;
    const size = event.rows || 10;

    this.currentPage.set(page);
    this.pageSize.set(size);

    this.fetchTransactions();
  }

  fetchTransactions() {
    this.loading.set(true);

    this.ledgerService
      .getTransactions({
        storeId: this.selectedStoreId() || undefined,
        status: this.selectedStatus() || undefined,
        paymentMethod: this.selectedMethod() || undefined,
        search: this.searchQuery() || undefined,
        page: this.currentPage(),
        size: this.pageSize(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({});
  }

  openDetail(tx: PaymentTransactionDto) {
    this.detailLoading.set(true);
    this.showDetailDialog.set(true);
    this.selectedTxDetail.set(null);

    this.financeService
      .getPaymentDetail(tx.id)
      .pipe(finalize(() => this.detailLoading.set(false)))
      .subscribe({
        next: (detail) => this.selectedTxDetail.set(detail),
        error: (err) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Không thể tải chi tiết giao dịch: ' + (err?.error?.message || err.message),
          });
          this.showDetailDialog.set(false);
        },
      });
  }

  exportExcel() {
    this.messageService.add({severity: 'warn', summary: 'Chưa khả dụng',
      detail: 'Excel đóng ca chưa được triển khai. Dùng màn hình Đối soát thanh toán để tải CSV của trang hiện tại.'});
  }

  getBadgeClass(method: string): string {
    switch (method?.toUpperCase()) {
      case 'CASH':
        return 'bg-emerald-50 text-emerald-700 border-emerald-200';
      case 'VIETQR':
      case 'PAYOS_QR':
        return 'bg-indigo-50 text-indigo-700 border-indigo-200';
      case 'CREDIT_CARD':
        return 'bg-amber-50 text-amber-700 border-amber-200';
      default:
        return 'bg-gray-50 text-gray-700 border-gray-200';
    }
  }

  getMethodName(method: string): string {
    const found = this.paymentMethods.find((m) => m.value === method);
    return found ? found.label : method || 'Khác';
  }

  getStatusBadgeClass(status: string): string {
    switch (status?.toUpperCase()) {
      case 'SUCCESS':
        return 'bg-emerald-100 text-emerald-800 border-emerald-300';
      case 'PENDING':
        return 'bg-amber-100 text-amber-800 border-amber-300';
      case 'FAILED':
        return 'bg-rose-100 text-rose-800 border-rose-300';
      default:
        return 'bg-gray-100 text-gray-800 border-gray-300';
    }
  }

  getReconciliationBadgeClass(status: string): string {
    switch (status) {
      case 'MATCHED':
        return 'bg-emerald-100 text-emerald-800 border-emerald-300';
      case 'AMOUNT_MISMATCH':
        return 'bg-amber-100 text-amber-800 border-amber-300';
      case 'UNMATCHED_PAYMENT':
      case 'MISSING_PAYMENT_EVIDENCE':
        return 'bg-rose-100 text-rose-800 border-rose-300';
      case 'SETTLEMENT_PENDING':
      case 'PENDING':
        return 'bg-blue-100 text-blue-800 border-blue-300';
      default:
        return 'bg-gray-100 text-gray-700 border-gray-200';
    }
  }

  getReconciliationLabel(status: string): string {
    switch (status) {
      case 'MATCHED':
        return 'Khớp hoàn toàn';
      case 'AMOUNT_MISMATCH':
        return 'Lệch số tiền';
      case 'UNMATCHED_PAYMENT':
        return 'Chưa khớp đơn';
      case 'MISSING_PAYMENT_EVIDENCE':
        return 'Thiếu chứng từ';
      case 'SETTLEMENT_PENDING':
        return 'Chờ sao kê';
      case 'PENDING':
        return 'Đang chờ xử lý';
      default:
        return status;
    }
  }
}
