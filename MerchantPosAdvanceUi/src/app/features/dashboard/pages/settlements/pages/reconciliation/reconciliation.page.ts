import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { finalize, Subscription } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { SettlementEvidenceService } from '../../../../../../core/services/finance/settlement-evidence.service';
import { SettlementEvidence, SettlementQuery, SettlementSortField } from '../../../../../../shared/interfaces/settlement-evidence.interface';
const sortFields = new Set<SettlementSortField>(['createdAt', 'id', 'paymentMethod', 'amount', 'status']);
const methodLabels: Record<string, string> = {
  CASH: 'Tiền mặt', MANUAL_TRANSFER: 'Chuyển khoản thủ công', PAYOS_QR: 'Chuyển khoản QR', DEBT: 'Ghi nợ',
  BANK_CARD: 'Thẻ ngân hàng', ONLINE: 'Trực tuyến',
};
const paymentLabels: Record<string, string> = {
  SUCCESS: 'Thành công', PENDING: 'Đang xử lý', UNKNOWN: 'Chưa xác định', FAILED: 'Thất bại',
  CANCELLED: 'Đã hủy', EXPIRED: 'Hết hạn', REFUNDED: 'Đã hoàn',
};
const matchLabels: Record<string, string> = {
  MATCHED_PAYMENT_ORDER: 'Khớp chứng từ', AMOUNT_MISMATCH: 'Lệch số tiền thu',
  ALLOCATION_TOTAL_MISMATCH: 'Lệch tổng phân bổ', MISSING_ALLOCATION_EVIDENCE: 'Chưa xác minh phân bổ',
  MISSING_ORDER_EVIDENCE: 'Chưa có chứng từ đơn', MISSING_AMOUNT_EVIDENCE: 'Thiếu dữ liệu tiền',
  PAYMENT_OUTCOME_UNRESOLVED: 'Chưa chốt thanh toán', ORDER_NOT_FINAL: 'Đơn chưa hoàn tất',
};

@Component({standalone: true, imports: [CommonModule, FormsModule, RouterLink, TableModule, DialogModule],
  templateUrl: './reconciliation.page.html', styleUrl: './reconciliation.page.css', changeDetection: ChangeDetectionStrategy.OnPush})
export class ReconciliationPage {
  readonly auth = inject(AuthorizationFacade); readonly p = PERMISSIONS;
  private readonly api = inject(SettlementEvidenceService); private readonly destroyRef = inject(DestroyRef);
  readonly rows = signal<SettlementEvidence[]>([]); readonly total = signal(0); readonly loading = signal(false);
  readonly error = signal<string | null>(null); readonly selected = signal<SettlementEvidence | null>(null);
  readonly notice = signal<string | null>(null); readonly exporting = signal(false);
  fromDate = ''; toDate = ''; method = ''; status = ''; search = ''; page = 0; size = 10;
  sortField: SettlementSortField = 'createdAt'; sortOrder: 1 | -1 = -1;
  readonly methods = Object.entries(methodLabels).filter(([key]) => ['CASH', 'MANUAL_TRANSFER', 'PAYOS_QR'].includes(key));
  readonly statuses = Object.entries(paymentLabels).filter(([key]) => ['SUCCESS', 'PENDING', 'UNKNOWN', 'FAILED'].includes(key));
  private request?: Subscription; private exportRequest?: Subscription; private activeReadKey?: string;
  constructor() { effect(() => {
    this.auth.ready(); this.auth.context.currentStoreId(); this.auth.can(this.p.FINANCE.PAYMENT_RECONCILIATION);
    untracked(() => {
      this.request?.unsubscribe(); this.exportRequest?.unsubscribe();
      this.page = 0; this.exporting.set(false); this.notice.set(null); this.loading.set(false);
      this.error.set(null); this.rows.set([]); this.total.set(0); this.selected.set(null);
      this.reload();
    });
  }); }
  query(): SettlementQuery {
    return {storeId: this.auth.context.currentStoreId() ?? undefined, fromDate: this.fromDate || undefined,
      toDate: this.toDate || undefined, paymentMethod: this.method || undefined, status: this.status || undefined,
      search: this.search.trim() || undefined, page: this.page, size: this.size,
      sort: `${this.sortField},${this.sortOrder === 1 ? 'asc' : 'desc'}`};
  }
  filter() {
    if (this.fromDate && this.toDate && this.fromDate > this.toDate) {
      this.error.set('Ngày bắt đầu không được sau ngày kết thúc.');
      return;
    }
    this.page = 0;
    this.reload();
  }
  resetFilters() {
    this.fromDate = this.toDate = this.method = this.status = this.search = '';
    this.sortField = 'createdAt'; this.sortOrder = -1;
    this.filter();
  }
  lazy(event: TableLazyLoadEvent) {
    const rows = event.rows ?? this.size;
    if (rows > 0) this.size = rows;
    const field = event.sortField;
    const valid = typeof field === 'string' && sortFields.has(field as SettlementSortField);
    const next = valid ? field as SettlementSortField : this.sortField;
    const direction = valid && (event.sortOrder === 1 || event.sortOrder === -1) ? event.sortOrder : this.sortOrder;
    const changed = next !== this.sortField || direction !== this.sortOrder;
    this.sortField = next;
    this.sortOrder = direction;
    this.page = changed ? 0 : Math.floor(Math.max(0, event.first ?? 0) / this.size);
    this.reload();
  }
  methodLabel(method: string) { return methodLabels[method] ?? 'Phương thức khác'; }
  paymentLabel(status: string) { return paymentLabels[status] ?? 'Chưa xác định'; }
  matchLabel(status: string) { return matchLabels[status] ?? 'Cần kiểm tra'; }
  orderLabel(status: string | null) {
    if (status === 'COMPLETED') return 'Đã hoàn tất';
    if (status === 'PAID') return 'Đã thanh toán';
    if (status === 'FULFILLED') return 'Đã giao';
    if (status === 'AWAITING_PAYMENT' || status === 'PENDING_PAYMENT') return 'Chờ thanh toán';
    return status ? paymentLabels[status] ?? 'Chưa chốt' : 'Chưa có chứng từ';
  }
  bankLabel(status: string) { return status === 'NOT_APPLICABLE_CASH' ? 'Không áp dụng (tiền mặt)' : 'Chưa có sao kê xác thực'; }
  basisLabel(basis: SettlementEvidence['comparisonBasis']) {
    if (basis === 'CHECKOUT_ALLOCATION') return 'Khoản phải thu của giao dịch theo phân bổ';
    if (basis === 'ORDER_TOTAL') return 'Tổng đơn (giao dịch cũ không có phân bổ)';
    return 'Chưa đủ chứng cứ xác định khoản phải thu';
  }
  tone(status: string) {
    if (status === 'SUCCESS' || status === 'MATCHED_PAYMENT_ORDER') return 'ok';
    if (['AMOUNT_MISMATCH', 'ALLOCATION_TOTAL_MISMATCH', 'FAILED', 'CANCELLED'].includes(status)) return 'bad';
    return 'warn';
  }
  // Never coerce money through floating point merely to format a possibly large BigDecimal.
  money(value?: string | null) {
    if (value == null) return '—';
    const match = /^(-?)(\d+)(?:\.(\d+))?$/.exec(value);
    if (!match) return '—';
    const fraction = (match[3] ?? '').replace(/0+$/, '');
    return `${match[1] === '-' ? '−' : ''}${match[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.')}${fraction ? ',' + fraction : ''} ₫`;
  }
  reload() {
    if (!this.auth.ready() || !this.auth.can(this.p.FINANCE.PAYMENT_RECONCILIATION)) return;
    const query = this.query(); const key = JSON.stringify(query);
    if (this.loading() && this.activeReadKey === key) return;
    this.request?.unsubscribe();
    this.activeReadKey = key;
    this.loading.set(true); this.error.set(null); this.selected.set(null);
    this.request = this.api.read(query).pipe(finalize(() => this.loading.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => { this.rows.set(result.content); this.total.set(result.totalElements); },
      error: () => { this.rows.set([]); this.total.set(0); this.error.set('Không thể tải đối soát. Kiểm tra quyền, cửa hàng và khoảng ngày rồi thử lại.'); },
    });
  }
  export() {
    if (this.exporting() || !this.auth.can('FINANCE_EXPORT')) return;
    this.exporting.set(true); this.error.set(null); this.notice.set(null);
    this.exportRequest = this.api.export(this.query()).pipe(finalize(() => this.exporting.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({
      next: file => {
        const url = URL.createObjectURL(new Blob(['\ufeff',file.csv],{type: 'text/csv;charset=utf-8'}));
        const link = document.createElement('a'); link.href = url; link.download = file.filename; link.click(); URL.revokeObjectURL(url);
        this.notice.set(`Đã nhận ${file.exportedRows}/${file.totalRows} dòng từ server để tải CSV của trang hiện tại.`);
      }, error: () => this.error.set('Không thể xuất dữ liệu. Chưa có tệp được xác nhận từ server.'),
    });
  }
}
