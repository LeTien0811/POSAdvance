import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription, timeout } from 'rxjs';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';

type Format = 'DOCX' | 'XLSX';
interface ExportTicket { fileCode: string; expiresAt: string; fileName: string; format: Format; }

const ROUTE = '/api/v1/tax/aggregation/assistant-exports';
const MIME: Record<Format, string> = {
  DOCX: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  XLSX: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
};
const PERIOD = /^\d{4}-(?:0[1-9]|1[0-2]|Q[1-4])$/;

@Component({
  selector: 'app-assistant-tax-export',
  standalone: true,
  imports: [DatePipe, FormsModule],
  templateUrl: './assistant-tax-export.component.html',
  styleUrl: './assistant-tax-export.component.css',
})
export class AssistantTaxExportComponent {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthorizationFacade);
  private readonly workspace = inject(WorkspaceRequestContext);
  private active?: Subscription;
  private revision = 0;
  private expiryTimer?: ReturnType<typeof setTimeout>;
  private readonly scope = computed(() => {
    const subject = this.auth.subjectId(), merchant = this.auth.merchantId(), membership = this.auth.membershipId();
    const type = this.workspace.contextType(), id = this.workspace.contextId();
    const verified = (type === 'MERCHANT' && id === merchant) ||
      (type === 'STORE' && !!id && id === this.workspace.storeId());
    if (!this.auth.ready() || !subject || !merchant || !membership || !verified
      || !this.auth.can(PERMISSIONS.ACCOUNTING.TAX_REPORT)) return null;
    return JSON.stringify([subject, merchant, membership, type, id]);
  });
  readonly storeScope = computed(() => this.workspace.contextType() === 'STORE');
  readonly allowed = computed(() => !!this.scope());
  readonly open = signal(false);
  readonly period = signal('');
  readonly format = signal<Format | ''>('');
  readonly normalizedPeriod = computed(() => this.period().trim().toUpperCase());
  readonly valid = computed(() => PERIOD.test(this.normalizedPeriod()) && !!this.format());
  readonly busy = signal<'create' | 'download' | null>(null);
  readonly ticket = signal<(ExportTicket & { period: string }) | null>(null);
  readonly error = signal('');
  readonly notice = signal('');

  constructor() {
    effect(() => { this.scope(); this.reset(); });
    const subscription = this.workspace.changed.subscribe(() => this.reset());
    inject(DestroyRef).onDestroy(() => { subscription.unsubscribe(); this.reset(); });
  }

  toggle(): void {
    if (this.open()) { this.reset(); return; }
    this.open.set(true);
  }

  private reset(): void {
    this.revision++;
    this.active?.unsubscribe();
    clearTimeout(this.expiryTimer);
    this.open.set(false); this.busy.set(null); this.ticket.set(null);
    this.period.set(''); this.format.set('');
    this.error.set(''); this.notice.set('');
  }

  private expire(): void {
    this.ticket.set(null);
    this.error.set('Tệp không còn khả dụng. Vui lòng tạo lại tệp.');
  }

  private fail(error: {status?: number}): void {
    this.busy.set(null);
    switch (error.status) {
      case 401: this.error.set('Phiên đăng nhập đã hết. Vui lòng đăng nhập lại.'); break;
      case 403: this.ticket.set(null); this.error.set('Bạn không có quyền xuất báo cáo tại đây. Hãy kiểm tra quyền ở không gian Doanh nghiệp.'); break;
      case 404: this.expire(); break;
      case 400: this.error.set('Kỳ báo cáo chưa hợp lệ. Hãy nhập theo mẫu năm-tháng hoặc năm-Qsố quý.'); break;
      case 422: this.error.set('Không thể tạo tệp cho kỳ này. Hãy kiểm tra thiết lập thuế hoặc thử kỳ ngắn hơn.'); break;
      case 429: this.error.set('Đã chạm giới hạn tạo tệp. Vui lòng đợi rồi thử lại.'); break;
      default: this.error.set('Chưa thực hiện được thao tác. Vui lòng thử lại.');
    }
  }

  create(): void {
    const scope = this.scope(), format = this.format(), period = this.normalizedPeriod();
    if (!scope || !this.open() || !format || !this.valid() || this.busy()) return;
    const revision = ++this.revision;
    const current = () => this.revision === revision && this.scope() === scope;
    clearTimeout(this.expiryTimer);
    this.busy.set('create'); this.ticket.set(null); this.error.set(''); this.notice.set('');
    this.active = this.http.post<ExportTicket>(ROUTE, {period, format}, {withCredentials: true})
      .pipe(timeout(60000)).subscribe({
      next: ticket => {
        if (!current()) return;
        this.busy.set(null);
        const remaining = Date.parse(ticket?.expiresAt) - Date.now();
        if (ticket?.format !== format || !/^[A-Za-z0-9_-]{8,200}$/.test(ticket?.fileCode ?? '')
          || !Number.isFinite(remaining) || remaining <= 0 || typeof ticket.fileName !== 'string') {
          this.error.set('Máy chủ chưa trả về tệp còn hiệu lực.'); return;
        }
        const created = { ...ticket, period };
        this.ticket.set(created);
        this.expiryTimer = setTimeout(() => {
          if (this.ticket() === created && this.scope() === scope) this.expire();
        }, Math.min(remaining, 2147483647));
      },
      error: error => { if (current()) this.fail(error); },
    });
  }

  download(): void {
    const scope = this.scope(), ticket = this.ticket();
    if (!scope || !ticket || !this.open() || this.busy()) return;
    if (Date.parse(ticket.expiresAt) <= Date.now()) { this.expire(); return; }
    const revision = ++this.revision;
    const current = () => this.revision === revision && this.scope() === scope && this.ticket() === ticket;
    this.busy.set('download'); this.error.set(''); this.notice.set('');
    this.active = this.http.get(`${ROUTE}/${encodeURIComponent(ticket.fileCode)}`,
      {responseType: 'blob', withCredentials: true}).pipe(timeout(60000)).subscribe({
      next: blob => {
        if (this.revision === revision && this.scope() === scope) this.busy.set(null);
        if (!current()) return;
        if (!blob.size || blob.type !== MIME[ticket.format]) {
          this.error.set('Máy chủ không trả về tệp hợp lệ. Không tải xuống.'); return;
        }
        const url = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        const filename = ticket.fileName.trim();
        anchor.download = /^[\p{L}\p{N}_. -]{1,150}$/u.test(filename) &&
          filename.toLowerCase().endsWith('.' + ticket.format.toLowerCase())
          ? filename : `bang-ke-ban-ra.${ticket.format.toLowerCase()}`;
        try { anchor.click(); } finally { setTimeout(() => URL.revokeObjectURL(url), 0); }
        this.notice.set('Đã gửi tệp tới trình duyệt.');
      },
      error: error => {
        if (this.revision === revision && this.scope() === scope) {
          if (current()) this.fail(error);
          else this.busy.set(null);
        }
      },
    });
  }
}
