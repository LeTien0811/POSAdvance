import { CommonModule, registerLocaleData } from '@angular/common';
import localeVi from '@angular/common/locales/vi';
import {
  ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TableModule } from 'primeng/table';
import { Subscription, finalize } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { AccountingTaxService } from '../../../../../../core/services/finance/accounting-tax.service';
import {
  TaxAggregation, TaxAggregationConfig, TaxFilingPeriod, TaxReconciliation,
} from '../../../../../../shared/interfaces/accounting-tax.interface';

registerLocaleData(localeVi);

const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
const QUARTER = /^\d{4}-Q[1-4]$/;
const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

function currentVietnamMonth(): string {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit',
  }).format(new Date());
}

/** Bảng kê hỗ trợ khai thuế, không phải tờ khai chính thức. */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TableModule],
  templateUrl: './tax-aggregation.page.html',
  styleUrl: './tax-aggregation.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TaxAggregationPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(AccountingTaxService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.TAX_REPORT));

  readonly config = signal<TaxAggregationConfig | undefined>(undefined);
  readonly configLoading = signal(false);
  readonly configError = signal(false);
  readonly mode = signal<TaxFilingPeriod>('MONTHLY');
  readonly selectedMonth = signal(currentVietnamMonth());
  readonly selectedYear = signal(this.selectedMonth().slice(0, 4));
  readonly selectedQuarter = signal(String(Math.ceil(Number(this.selectedMonth().slice(5, 7)) / 3)));
  readonly period = computed(() => this.mode() === 'MONTHLY'
    ? this.selectedMonth()
    : `${this.selectedYear()}-Q${this.selectedQuarter()}`);
  readonly validPeriod = computed(() => (this.mode() === 'MONTHLY' ? MONTH : QUARTER).test(this.period()));
  readonly data = signal<TaxAggregation | null>(null);
  readonly reconciliation = signal<TaxReconciliation | null>(null);
  readonly reconciliationLoading = signal(false);
  readonly reconciliationError = signal<string | null>(null);
  readonly loading = signal(false);
  readonly exporting = signal<'csv' | 'xlsx' | null>(null);
  readonly error = signal<string | null>(null);
  readonly exportError = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly creditEvidence = computed(() => {
    const report = this.data();
    return !!report && (report.creditEvidence ??
      (report.totals.orderCount > 0 || (report.totals.returnCaseCount ?? 0) > 0));
  });
  readonly directEvidence = computed(() => {
    const direct = this.data()?.directTurnover;
    return direct && (direct.orderCount > 0 || direct.returnCaseCount > 0) ? direct : null;
  });
  readonly excelBlock = computed(() => {
    if (this.configLoading()) return 'Đang tải cấu hình kỳ của Chuỗi.';
    const report = this.data();
    if (!report) return 'Xem bảng kê trước khi xuất Excel.';
    // Keep historical evidence and exception-only workbooks independent of
    // the current profile. Preserve the existing empty Khấu trừ workbook.
    if (!this.creditEvidence() && !this.directEvidence() && !(report.exceptionCount && report.exceptionCount > 0) &&
        report.calculationMethod !== 'CREDIT_METHOD') return 'Chưa có chứng từ đủ điều kiện trong kỳ để xuất Excel.';
    return null;
  });

  private contextGuard = '';
  private configSeq = 0;
  private requestSeq = 0;
  private exportSeq = 0;
  private configRequest?: Subscription;
  private reportRequest?: Subscription;
  private reconciliationRequest?: Subscription;
  private exportRequest?: Subscription;

  constructor() {
    effect(() => {
      const key = this.contextKey();
      untracked(() => {
        if (key === this.contextGuard) return;
        this.contextGuard = key;
        this.configSeq++;
        this.configRequest?.unsubscribe();
        this.clearReport();
        this.config.set(undefined);
        this.configError.set(false);
        this.configLoading.set(false);
        this.mode.set('MONTHLY');
        const month = currentVietnamMonth();
        this.selectedMonth.set(month);
        this.selectedYear.set(month.slice(0, 4));
        this.selectedQuarter.set(String(Math.ceil(Number(month.slice(5, 7)) / 3)));
        if (key) this.loadConfig();
      });
    });
  }

  private contextKey(): string {
    const user = this.auth.membershipId();
    const merchant = this.auth.merchantId();
    if (!this.allowed() || !merchant || !user) return '';
    return JSON.stringify([merchant, user, this.auth.subjectId(), this.auth.membershipDomain(), this.auth.context.currentStoreId()]);
  }

  loadConfig(): void {
    const key = this.contextKey();
    if (!key || key !== this.contextGuard || this.configLoading()) return;
    const seq = ++this.configSeq;
    const reportSeq = this.requestSeq;
    this.configLoading.set(true);
    this.configError.set(false);
    this.configRequest = this.api.taxAggregationConfig()
      .pipe(finalize(() => {
        if (seq === this.configSeq && key === this.contextKey()) this.configLoading.set(false);
      }), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: value => {
          if (seq !== this.configSeq || key !== this.contextKey()) return;
          this.config.set(value);
          if (reportSeq === this.requestSeq && value.filingPeriod) this.onModeChange(value.filingPeriod);
        },
        error: () => {
          if (seq !== this.configSeq || key !== this.contextKey()) return;
          this.configError.set(true);
        },
      });
  }

  private clearReport(): void {
    this.requestSeq++;
    this.exportSeq++;
    this.reportRequest?.unsubscribe();
    this.exportRequest?.unsubscribe();
    this.reconciliationRequest?.unsubscribe();
    this.data.set(null);
    this.reconciliation.set(null);
    this.reconciliationError.set(null);
    this.reconciliationLoading.set(false);
    this.error.set(null);
    this.exportError.set(null);
    this.notice.set(null);
    this.loading.set(false);
    this.exporting.set(null);
  }

  onModeChange(value: TaxFilingPeriod): void {
    if (value !== 'MONTHLY' && value !== 'QUARTERLY') return;
    if (value === this.mode()) return;
    this.mode.set(value);
    this.clearReport();
  }

  onMonthChange(value: string): void {
    if (value === this.selectedMonth()) return;
    this.selectedMonth.set(value);
    this.clearReport();
  }

  onYearChange(value: string): void {
    const year = String(value ?? '');
    if (year === this.selectedYear()) return;
    this.selectedYear.set(year);
    this.clearReport();
  }

  onQuarterChange(value: string): void {
    if (value === this.selectedQuarter()) return;
    this.selectedQuarter.set(value);
    this.clearReport();
  }

  load(): void {
    const key = this.contextKey();
    if (!key || key !== this.contextGuard || this.configLoading()) return;
    if (!this.validPeriod()) {
      this.error.set('Chọn tháng hoặc quý và nhập năm hợp lệ.');
      return;
    }
    const period = this.period();
    this.clearReport();
    const seq = this.requestSeq;
    this.loading.set(true);
    this.reportRequest = this.api.taxAggregation(period)
      .pipe(finalize(() => {
        if (seq === this.requestSeq && key === this.contextKey()) this.loading.set(false);
      }), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: report => {
          if (seq !== this.requestSeq || key !== this.contextKey() || period !== this.period()) return;
          if (report.period !== period || report.merchantId !== this.auth.merchantId()) {
            this.error.set('Bảng kê trả về không khớp kỳ hoặc Chuỗi đang chọn. Hãy xem lại.');
            return;
          }
          this.data.set(report);
        },
        error: () => {
          if (seq !== this.requestSeq || key !== this.contextKey()) return;
          this.error.set('Không tải được bảng kê kỳ này. Kiểm tra quyền hoặc thử lại; không suy diễn nghĩa vụ thuế bằng 0.');
        },
      });
  }

  /** Giữ đối soát cũ riêng: không phụ thuộc vào Journal để xem hoặc tải bảng kê. */
  loadReconciliation(): void {
    const key = this.contextKey();
    const period = this.data()?.period;
    if (!key || key !== this.contextGuard || !period || period !== this.period() ||
        !this.creditEvidence() || this.reconciliationLoading()) return;
    const seq = this.requestSeq;
    this.reconciliation.set(null);
    this.reconciliationError.set(null);
    this.reconciliationLoading.set(true);
    this.reconciliationRequest = this.api.taxReconciliation(period)
      .pipe(finalize(() => {
        if (seq === this.requestSeq && key === this.contextKey()) this.reconciliationLoading.set(false);
      }), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: result => {
          if (seq !== this.requestSeq || key !== this.contextKey()) return;
          if (result.period !== period || result.merchantId !== this.auth.merchantId()) {
            this.reconciliationError.set('Đối soát không khớp kỳ hoặc Chuỗi đang chọn. Không suy diễn chênh lệch bằng 0.');
            return;
          }
          this.reconciliation.set(result);
        },
        error: () => {
          if (seq !== this.requestSeq || key !== this.contextKey()) return;
          this.reconciliationError.set('Không đối soát được với sổ kế toán. Không suy diễn chênh lệch bằng 0.');
        },
      });
  }

  exportCsv(): void { this.download('csv'); }

  exportExcel(): void { this.download('xlsx'); }

  private download(format: 'csv' | 'xlsx'): void {
    const key = this.contextKey();
    const report = this.data();
    if (!key || key !== this.contextGuard || this.loading() || this.exporting() || !report
        || report.merchantId !== this.auth.merchantId()
        || report.period !== this.period() || (format === 'xlsx' && this.excelBlock())
        || (format === 'csv' && !this.creditEvidence())) return;
    const period = report.period;
    const seq = ++this.exportSeq;
    const current = () => !this.destroyRef.destroyed && seq === this.exportSeq && key === this.contextKey() && this.data() === report
      && this.period() === period;
    this.exporting.set(format);
    this.exportError.set(null);
    this.notice.set(null);
    const download = format === 'xlsx' ? this.api.exportTaxExcel(period) : this.api.exportTaxCsv(period);
    this.exportRequest = download.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        if (!current()) return;
        this.exporting.set(null);
        if (!blob?.size || (format === 'xlsx' && blob.type !== XLSX_MIME)) {
          this.exportError.set('Máy chủ không trả về tệp hợp lệ. Không tải xuống.');
          return;
        }
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = format === 'xlsx' ? `bang-ke-ban-ra-${period}.xlsx` : `tax-supporting-data-${period}.csv`;
        try {
          link.click();
          this.notice.set('Đã gửi tệp tới trình duyệt. Đây là dữ liệu hỗ trợ, không phải tờ khai chính thức.');
        } finally {
          URL.revokeObjectURL(url);
        }
      },
      error: async (error: unknown) => {
        if (!current()) return;
        const message = await exportFailure(error, format);
        if (!current()) return;
        this.exporting.set(null);
        this.exportError.set(message);
      },
    });
  }

  categoryLabel(category: string): string {
    return ({ TAXABLE: 'Chịu thuế', NON_TAXABLE: 'Không chịu thuế', KCT: 'Không chịu thuế (KCT)',
      KKKNT: 'Không kê khai, không nộp (KKKNT)', OUTSIDE_SCOPE: 'Ngoài phạm vi' } as Record<string, string>)[category]
      ?? category;
  }
}

async function exportFailure(error: unknown, format: 'csv' | 'xlsx'): Promise<string> {
  const failure = error as { status?: number; error?: unknown } | null;
  if (failure?.status === 403) return 'Bạn không có quyền xuất báo cáo thuế trong ngữ cảnh này.';
  if (failure?.status === 401) return 'Phiên đăng nhập đã hết. Vui lòng đăng nhập lại.';
  if (failure?.status === 400) return 'Kỳ báo cáo không hợp lệ. Hãy chọn lại kỳ.';
  if (format === 'xlsx' && failure?.status === 422) {
    let payload = failure?.error;
    try {
      if (payload instanceof Blob) payload = payload.size <= 16_384 ? JSON.parse(await payload.text()) : null;
    } catch { payload = null; }
    const detail = payload as { code?: unknown; status?: unknown; message?: unknown; title?: unknown; detail?: unknown } | null;
    switch (detail?.code ?? detail?.status ?? detail?.title ?? detail?.message) {
      case 'TAX_EXPORT_DIRECT_METHOD_UNSUPPORTED':
        return 'Chưa hỗ trợ xuất Excel cho phương pháp Trực tiếp.';
      case 'TAX_EXPORT_CONFIGURATION_REQUIRED':
        return 'Cần cấu hình phương pháp Khấu trừ để xuất Excel.';
      case 'TAX_EXPORT_DETAIL_LIMIT_EXCEEDED': {
        const message = detail?.detail ?? detail?.message;
        const limit = typeof message === 'string' ? /giới hạn ([\d., ]+) dòng/i.exec(message)?.[1]?.trim() : null;
        return `Kỳ này vượt giới hạn${limit ? ' ' + limit : ''} dòng chi tiết. Vui lòng chọn kỳ ngắn hơn.`;
      }
      default: return 'Không xuất được Excel do kỳ này chưa đáp ứng điều kiện. Hãy thử kỳ ngắn hơn hoặc kiểm tra cấu hình.';
    }
  }
  return format === 'xlsx' ? 'Không tải được Excel. Vui lòng thử lại.' : 'Không tải được CSV. Vui lòng thử lại.';
}
