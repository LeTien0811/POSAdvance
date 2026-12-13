import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { finalize, Subscription } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { SettlementEvidenceService } from '../../../../../../core/services/finance/settlement-evidence.service';
import { SettlementEvidence, SettlementQuery } from '../../../../../../shared/interfaces/settlement-evidence.interface';
@Component({standalone: true, imports: [CommonModule, FormsModule, RouterLink, TableModule],
  templateUrl: './reconciliation.page.html', changeDetection: ChangeDetectionStrategy.OnPush})
export class ReconciliationPage {
  readonly auth = inject(AuthorizationFacade); readonly p = PERMISSIONS;
  private readonly api = inject(SettlementEvidenceService); private readonly destroyRef = inject(DestroyRef);
  readonly rows = signal<SettlementEvidence[]>([]); readonly total = signal(0); readonly loading = signal(false);
  readonly error = signal<string | null>(null); readonly selected = signal<SettlementEvidence | null>(null);
  readonly notice = signal<string | null>(null); readonly exporting = signal(false);
  fromDate = ''; toDate = ''; method = ''; status = ''; search = ''; page = 0; size = 10;
  private request?: Subscription; private exportRequest?: Subscription; private activeReadKey?: string;
  constructor() { effect(() => {
    this.auth.ready(); this.auth.context.currentStoreId(); this.auth.can(this.p.FINANCE.PAYMENT_RECONCILIATION);
    untracked(() => { this.request?.unsubscribe(); this.exportRequest?.unsubscribe(); this.exporting.set(false); this.notice.set(null); this.loading.set(false); this.rows.set([]); this.total.set(0); this.selected.set(null); this.reload(); });
  }); }
  query(): SettlementQuery {
    return {storeId: this.auth.context.currentStoreId() ?? undefined, fromDate: this.fromDate || undefined,
      toDate: this.toDate || undefined, paymentMethod: this.method || undefined, status: this.status || undefined,
      search: this.search || undefined, page: this.page, size: this.size};
  }
  filter() { this.page = 0; this.reload(); }
  lazy(event: TableLazyLoadEvent) { this.size = event.rows ?? 10; this.page = Math.floor((event.first ?? 0)/this.size); this.reload(); }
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
