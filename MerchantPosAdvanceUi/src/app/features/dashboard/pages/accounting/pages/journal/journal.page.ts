import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule, registerLocaleData } from '@angular/common';
import localeVi from '@angular/common/locales/vi';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { Subscription, finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { AccountingTaxService } from '../../../../../../core/services/finance/accounting-tax.service';
import { ChartOfAccounts, JournalDetail, JournalSummary } from '../../../../../../shared/interfaces/accounting-tax.interface';

registerLocaleData(localeVi);

/** WP-08: sổ nhật ký + hệ thống tài khoản, chỉ đọc; không sửa/xóa bút toán đã ghi. */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './journal.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class JournalPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(AccountingTaxService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.ACCOUNTING_REPORT));
  readonly rows = signal<JournalSummary[]>([]);
  readonly total = signal(0);
  readonly detail = signal<JournalDetail | null>(null);
  readonly chart = signal<ChartOfAccounts | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  status = ''; fromDate = ''; toDate = ''; page = 0; size = 20;
  private request?: Subscription;

  constructor() { queueMicrotask(() => { this.load(); this.loadChart(); }); }

  filter(): void { this.page = 0; this.load(); }
  lazy(e: TableLazyLoadEvent): void {
    this.size = e.rows ?? 20;
    this.page = Math.floor((e.first ?? 0) / this.size);
    this.load();
  }
  load(): void {
    if (!this.allowed()) return;
    this.request?.unsubscribe();
    this.error.set(null); this.loading.set(true);
    this.request = this.api.journalEntries(this.page, this.size, this.status || undefined,
      this.fromDate || undefined, this.toDate || undefined)
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: p => { this.rows.set(p.content ?? []); this.total.set(p.totalElements ?? 0); },
        error: () => { this.rows.set([]); this.total.set(0);
          this.error.set('Không tải được sổ nhật ký. Kiểm tra quyền ACCOUNTING_REPORT và ngữ cảnh Merchant; không suy diễn là chưa có bút toán.'); },
      });
  }
  open(row: JournalSummary): void {
    this.error.set(null);
    this.api.journalEntry(row.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.detail.set(d),
      error: () => this.error.set('Không tải được chi tiết bút toán.'),
    });
  }
  private loadChart(): void {
    if (!this.allowed()) return;
    this.api.chartOfAccounts().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: c => this.chart.set(c),
      error: () => this.chart.set(null),
    });
  }
  statusLabel(s: string): string {
    return ({ DRAFT: 'Nháp', POSTED: 'Đã ghi sổ', REVERSED: 'Đã đảo' } as Record<string, string>)[s] ?? s;
  }
}
