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
import {
  PostingObligationDetail, PostingObligationSummary,
} from '../../../../../../shared/interfaces/accounting-tax.interface';

registerLocaleData(localeVi);

/**
 * Đối soát nghĩa vụ ghi sổ (DEC-ACC-02 / DEC-AUTH-11).
 * Đọc danh sách/chi tiết bằng ACCOUNTING_RECONCILIATION; thử lại là mutation
 * riêng bằng ACCOUNTING_POSTING_RETRY, chỉ ghi sổ từ snapshot đã persist phía
 * server — màn hình không gửi số tiền và không sửa snapshot.
 * Merchant xác định từ WorkingContext phía server, không gửi merchantId.
 */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './posting-obligations.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PostingObligationsPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(AccountingTaxService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.ACCOUNTING_RECONCILIATION));
  readonly canRetry = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.ACCOUNTING_POSTING_RETRY));
  readonly rows = signal<PostingObligationSummary[]>([]);
  readonly total = signal(0);
  readonly detail = signal<PostingObligationDetail | null>(null);
  readonly loading = signal(false);
  readonly retryingId = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  status = ''; sourceType = ''; page = 0; size = 20;
  private request?: Subscription;

  constructor() { queueMicrotask(() => this.load()); }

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
    this.request = this.api.postingObligations(this.page, this.size,
      this.status || undefined, this.sourceType.trim() || undefined)
      .pipe(finalize(() => this.loading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: p => { this.rows.set(p.content ?? []); this.total.set(p.totalElements ?? 0); },
        error: () => { this.rows.set([]); this.total.set(0);
          this.error.set('Không tải được danh sách nghĩa vụ ghi sổ. Kiểm tra quyền ACCOUNTING_RECONCILIATION và ngữ cảnh Merchant; không suy diễn là chưa có nghĩa vụ nào.'); },
      });
  }
  open(row: PostingObligationSummary): void {
    this.error.set(null);
    this.api.postingObligation(row.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.detail.set(d),
      error: () => this.error.set('Không tải được chi tiết nghĩa vụ ghi sổ.'),
    });
  }
  /** Chỉ thử lại nghĩa vụ chưa ghi sổ; server vẫn chặn kỳ đóng và giữ nguyên snapshot. */
  retry(row: PostingObligationSummary): void {
    if (!this.canRetry() || row.status === 'POSTED' || this.retryingId()) return;
    this.error.set(null); this.notice.set(null); this.retryingId.set(row.id);
    this.api.retryPostingObligation(row.id)
      .pipe(finalize(() => this.retryingId.set(null)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: r => {
          this.notice.set(r.status === 'POSTED'
            ? 'Đã ghi sổ thành công từ snapshot đã lưu.'
            : `Thử lại xong, trạng thái hiện tại: ${this.statusLabel(r.status)}. Xem chi tiết để biết lý do.`);
          this.load();
          if (this.detail()?.id === row.id) this.open(row);
        },
        error: () => this.error.set('Thử lại không thành công. Kiểm tra quyền ACCOUNTING_POSTING_RETRY, kỳ kế toán còn mở và lý do thất bại trong chi tiết.'),
      });
  }
  statusLabel(s: string): string {
    return ({ PENDING: 'Chờ ghi sổ', POSTED: 'Đã ghi sổ', FAILED: 'Ghi sổ thất bại' } as Record<string, string>)[s] ?? s;
  }
}
