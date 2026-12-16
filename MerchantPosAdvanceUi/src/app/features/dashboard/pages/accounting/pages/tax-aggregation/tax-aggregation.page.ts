import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule, registerLocaleData } from '@angular/common';
import localeVi from '@angular/common/locales/vi';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { AccountingTaxService } from '../../../../../../core/services/finance/accounting-tax.service';
import { TaxAggregation, TaxReconciliation } from '../../../../../../shared/interfaces/accounting-tax.interface';

registerLocaleData(localeVi);

/** WP-09/10: tổng hợp dữ liệu hỗ trợ khai thuế theo kỳ; không phải tờ khai chính thức. */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TableModule],
  templateUrl: './tax-aggregation.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TaxAggregationPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(AccountingTaxService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.TAX_REPORT));
  readonly data = signal<TaxAggregation | null>(null);
  readonly reconciliation = signal<TaxReconciliation | null>(null);
  readonly reconciliationError = signal<string | null>(null);
  readonly loading = signal(false);
  readonly exporting = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  period = new Date().toISOString().slice(0, 7); // YYYY-MM

  load(): void {
    if (!this.allowed() || !/^\d{4}-\d{2}$/.test(this.period)) {
      this.error.set('Chọn kỳ báo cáo hợp lệ (tháng/năm).'); return;
    }
    this.error.set(null); this.notice.set(null); this.loading.set(true);
    this.api.taxAggregation(this.period)
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: d => { this.data.set(d); this.loadReconciliation(); },
        error: () => { this.data.set(null);
          this.error.set('Không tổng hợp được dữ liệu kỳ này. Kiểm tra quyền báo cáo thuế và hồ sơ thuế; không suy diễn nghĩa vụ thuế bằng 0.'); },
      });
  }
  private loadReconciliation(): void {
    this.reconciliation.set(null); this.reconciliationError.set(null);
    this.api.taxReconciliation(this.period)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => this.reconciliation.set(r),
        error: () => this.reconciliationError.set(
          'Không đối soát được với sổ kế toán TK 33311. Không suy diễn chênh lệch bằng 0.'),
      });
  }
  exportCsv(): void {
    if (!this.allowed() || this.exporting()) return;
    this.exporting.set(true); this.error.set(null);
    this.api.exportTaxCsv(this.period)
      .pipe(finalize(() => this.exporting.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: blob => {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url; a.download = `tax-supporting-data-${this.period}.csv`; a.click();
          URL.revokeObjectURL(url);
          this.notice.set('Đã xuất CSV dữ liệu hỗ trợ khai thuế. Đây không phải tờ khai chính thức và chưa nộp cơ quan thuế.');
        },
        error: () => this.error.set('Không xuất được CSV từ server. Chưa xác nhận xuất thành công.'),
      });
  }
  categoryLabel(c: string): string {
    return ({ TAXABLE: 'Chịu thuế', NON_TAXABLE: 'Không chịu thuế', KCT: 'Không chịu thuế (KCT)',
      KKKNT: 'Không kê khai, không nộp (KKKNT)', OUTSIDE_SCOPE: 'Ngoài phạm vi' } as Record<string, string>)[c] ?? c;
  }
}
