import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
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

  // Chống race kỳ/ngữ cảnh: aggregation + reconciliation dùng chung một thế hệ
  // requestSeq nên đối soát của kỳ/ngữ cảnh cũ không ghép với tổng hợp mới;
  // export dùng seq riêng để tải lại không hủy xuất CSV đang chạy (và ngược lại).
  private requestSeq = 0;
  private exportSeq = 0;
  private lastContextKey: string | undefined = undefined;

  constructor() {
    // Đổi Merchant/người dùng (WorkingContext) thì số liệu đang xem thuộc
    // ngữ cảnh cũ: xóa stale và vô hiệu mọi response đang bay.
    effect(() => {
      const contextKey = this.contextKey();
      if (this.lastContextKey === undefined) { this.lastContextKey = contextKey; return; }
      if (contextKey === this.lastContextKey) return;
      this.lastContextKey = contextKey;
      this.clearStale();
    });
  }

  private contextKey(): string {
    return `${this.auth.merchantId() ?? ''}:${this.auth.membershipId() ?? ''}`;
  }

  private clearStale(): void {
    this.requestSeq++; this.exportSeq++;
    this.data.set(null); this.reconciliation.set(null); this.reconciliationError.set(null);
    this.error.set(null); this.notice.set(null);
    this.loading.set(false); this.exporting.set(false);
  }

  onPeriodChange(value: string): void {
    if (value === this.period) return;
    this.period = value;
    // Kỳ mới chưa tổng hợp: không để bảng/đối soát kỳ cũ đứng cạnh ô chọn kỳ mới.
    this.clearStale();
  }

  load(): void {
    if (!this.allowed() || !/^\d{4}-\d{2}$/.test(this.period)) {
      this.error.set('Chọn kỳ báo cáo hợp lệ (tháng/năm).'); return;
    }
    const requestedPeriod = this.period;
    const contextKey = this.contextKey();
    const seq = ++this.requestSeq;
    this.error.set(null); this.notice.set(null); this.loading.set(true);
    this.reconciliation.set(null); this.reconciliationError.set(null);
    this.api.taxAggregation(requestedPeriod)
      .pipe(finalize(() => { if (seq === this.requestSeq) this.loading.set(false); }),
        takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: d => {
          if (seq !== this.requestSeq || contextKey !== this.contextKey()) return;
          // Response phải đúng kỳ + Merchant đã yêu cầu, không nhận số liệu lạ.
          if (d.period !== requestedPeriod || d.merchantId !== this.auth.merchantId()) {
            this.data.set(null);
            this.error.set('Dữ liệu tổng hợp trả về không khớp kỳ/Merchant đang chọn. Hãy tổng hợp lại.');
            return;
          }
          this.data.set(d); this.loadReconciliation(seq, requestedPeriod, contextKey);
        },
        error: () => {
          if (seq !== this.requestSeq || contextKey !== this.contextKey()) return;
          this.data.set(null);
          this.error.set('Không tổng hợp được dữ liệu kỳ này. Kiểm tra quyền báo cáo thuế và hồ sơ thuế; không suy diễn nghĩa vụ thuế bằng 0.');
        },
      });
  }
  private loadReconciliation(seq: number, requestedPeriod: string, contextKey: string): void {
    this.reconciliation.set(null); this.reconciliationError.set(null);
    this.api.taxReconciliation(requestedPeriod)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          if (seq !== this.requestSeq || contextKey !== this.contextKey()) return;
          if (r.period !== requestedPeriod || r.merchantId !== this.auth.merchantId()) {
            this.reconciliationError.set(
              'Kết quả đối soát trả về không khớp kỳ/Merchant đang chọn. Không suy diễn chênh lệch bằng 0.');
            return;
          }
          this.reconciliation.set(r);
        },
        error: () => {
          if (seq !== this.requestSeq || contextKey !== this.contextKey()) return;
          this.reconciliationError.set(
            'Không đối soát được với sổ kế toán TK 33311. Không suy diễn chênh lệch bằng 0.');
        },
      });
  }
  exportCsv(): void {
    if (!this.allowed() || this.exporting()) return;
    // Chỉ xuất đúng kỳ của bảng đang xem; đổi kỳ đã clearStale nên data() rỗng.
    const requestedPeriod = this.data()?.period;
    if (!requestedPeriod || requestedPeriod !== this.period) return;
    const contextKey = this.contextKey();
    const seq = ++this.exportSeq;
    this.exporting.set(true); this.error.set(null);
    this.api.exportTaxCsv(requestedPeriod)
      .pipe(finalize(() => { if (seq === this.exportSeq) this.exporting.set(false); }),
        takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: blob => {
          // Đổi kỳ/ngữ cảnh trong lúc xuất: file thuộc ngữ cảnh cũ, không tải xuống gây nhầm lẫn.
          if (seq !== this.exportSeq || contextKey !== this.contextKey()
              || requestedPeriod !== this.period) return;
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url; a.download = `tax-supporting-data-${requestedPeriod}.csv`; a.click();
          URL.revokeObjectURL(url);
          this.notice.set('Đã xuất CSV dữ liệu hỗ trợ khai thuế. Đây không phải tờ khai chính thức và chưa nộp cơ quan thuế.');
        },
        error: () => {
          if (seq !== this.exportSeq || contextKey !== this.contextKey()) return;
          this.error.set('Không xuất được CSV từ server. Chưa xác nhận xuất thành công.');
        },
      });
  }
  categoryLabel(c: string): string {
    return ({ TAXABLE: 'Chịu thuế', NON_TAXABLE: 'Không chịu thuế', KCT: 'Không chịu thuế (KCT)',
      KKKNT: 'Không kê khai, không nộp (KKKNT)', OUTSIDE_SCOPE: 'Ngoài phạm vi' } as Record<string, string>)[c] ?? c;
  }
}
