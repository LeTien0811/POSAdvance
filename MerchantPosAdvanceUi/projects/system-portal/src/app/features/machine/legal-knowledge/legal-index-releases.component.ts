import { HttpClient } from '@angular/common/http';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { describeMachineProblem } from '@pos-advance/shared';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { finalize } from 'rxjs';
import { SystemSessionService } from '../../../core/system-session.service';
import { LEGAL_UPLOAD_SAME_ORIGIN } from './legal-knowledge.api';
import { ListPage } from './legal-review.api';

interface LegalIndexRelease {
  releaseId: string;
  status: string;
  chunkCount: number;
  embeddingModel: string;
  activatedAt: string | null;
}

@Component({
  selector: 'app-legal-index-releases',
  imports: [DialogModule, FormsModule, DatePipe, DecimalPipe],
  templateUrl: './legal-index-releases.component.html',
  styles: [`
    .index-list { width: 100%; border-collapse: collapse; }
    th, td { padding: .55rem; text-align: left; border-bottom: 1px solid var(--color-border-subtle); }
    nav { display: flex; gap: .5rem; margin-block-start: 1rem; }
    .no-chunks, [role=alert] { color: var(--color-error, #a12622); }
    .table-scroll { overflow-x: auto; }
    .command-panel { margin-block: 1rem; padding: .75rem; border: 1px solid var(--color-border-subtle); }
    .command-panel label { display: block; margin-bottom: .65rem; }
    .command-panel input, .command-panel textarea { display: block; width: 100%; margin-top: .25rem; }
    .command-panel button + button { margin-inline-start: .5rem; }

  `],
})
export class LegalIndexReleasesComponent {
  private readonly http = inject(HttpClient);
  private readonly session = inject(SystemSessionService);
  private readonly sameOrigin = inject(LEGAL_UPLOAD_SAME_ORIGIN);
  private readonly destroyRef = inject(DestroyRef);
  readonly opened = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly result = signal<ListPage<LegalIndexRelease> | null>(null);
  readonly command = signal<'build' | 'activate' | null>(null);
  readonly commandBusy = signal(false);
  readonly activeSnapshot = signal<{ current: LegalIndexRelease | null } | null>(null);
  readonly candidate = signal<LegalIndexRelease | null>(null);
  readonly notice = signal('');
  embeddingModel = '';
  reason = '';

  open() {
    if (!this.canRead()) return;
    this.opened.set(true);
    this.notice.set('');
    this.result.set(null);
    this.list();
  }
  list(offset = 0) {
    if (!this.opened() || !this.canRead() || this.busy() || this.commandBusy()) return;
    if (!this.sameOrigin) { this.error.set('Chưa cấu hình Gateway cùng origin.'); return; }
    this.error.set('');
    this.busy.set(true);
    this.http.get<{ data: ListPage<LegalIndexRelease> }>('/api/v1/legal-index-releases', {
      params: { offset, limit: 15 },
    }).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.busy.set(false))).subscribe({
      next: response => this.result.set(response.data),
      error: (error: unknown) => this.error.set(describeMachineProblem(error, 'Không tải được các phiên bản chỉ mục.')),
    });
  }
  close(): void {
    if (this.commandBusy()) return;
    this.resetCommand();
    this.opened.set(false);
  }

  askBuild(): void {
    if (!this.canOperate() || this.busy() || this.commandBusy()) return;
    this.resetCommand();
    this.error.set('');
    this.notice.set('');
    this.command.set('build');
  }

  askActivate(candidate: LegalIndexRelease): void {
    if (!this.canOperate() || this.busy() || this.commandBusy() || candidate.status !== 'STAGING'
      || candidate.chunkCount < 1 || !this.result()?.items.some(row => row === candidate)) return;
    this.resetCommand();
    this.error.set('');
    this.notice.set('');
    this.candidate.set(candidate);
    this.command.set('activate');
    this.commandBusy.set(true);
    // Listing page may not contain the active index; capture it independently for the server concurrency guard.
    this.http.get<{ data: ListPage<LegalIndexRelease> }>('/api/v1/legal-index-releases', {
      params: { status: 'ACTIVE', offset: 0, limit: 2 },
    }).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.commandBusy.set(false))).subscribe({
      next: ({ data }) => {
        if (!Array.isArray(data.items) || data.items.length > 1 || data.pagination.hasNext
          || data.items.some(row => row.status !== 'ACTIVE' || !row.releaseId)) {
          this.error.set('Không xác định được chỉ mục đang sử dụng. Chưa kích hoạt.');
          return;
        }
        this.activeSnapshot.set({ current: data.items[0] ?? null });
      },
      error: (error: unknown) => this.error.set(describeMachineProblem(error, 'Không kiểm tra được chỉ mục đang sử dụng.')),
    });
  }

  cancel(): void {
    if (!this.commandBusy()) this.resetCommand();
  }

  valid(): boolean {
    if (!this.canOperate() || this.commandBusy()) return false;
    const model = this.embeddingModel.trim(), reason = this.reason.trim();
    if (this.command() === 'build') return model.length > 0 && model.length <= 128;
    return this.command() === 'activate' && !!this.activeSnapshot() && !!this.candidate()
      && reason.length > 0 && reason.length <= 200;
  }

  confirm(): void {
    if (!this.valid()) return;
    const action = this.command();
    const candidate = this.candidate(), active = this.activeSnapshot();
    const base = '/api/v1/legal-index-releases';
    const request = action === 'build'
      ? this.http.post<{ data: LegalIndexRelease }>(base, { embeddingModel: this.embeddingModel.trim() })
      : this.http.post<{ data: LegalIndexRelease }>(base + '/' + encodeURIComponent(candidate!.releaseId) + '/activate',
          { expectedCurrentReleaseId: active!.current?.releaseId ?? null, reason: this.reason.trim() });
    this.commandBusy.set(true);
    this.error.set('');
    this.notice.set('');
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: ({ data }) => {
        this.commandBusy.set(false);
        this.resetCommand();
        if (action === 'build') {
          this.notice.set(data.status === 'STAGING'
            ? `Đã tạo chỉ mục chờ kích hoạt với ${data.chunkCount} đoạn. Chưa đổi chỉ mục đang sử dụng.`
            : 'Máy chủ chưa xác nhận tạo chỉ mục ở trạng thái chờ kích hoạt.');
        } else {
          this.notice.set(data.status === 'ACTIVE'
            ? 'Chỉ mục đã được kích hoạt.'
            : 'Máy chủ chưa xác nhận chỉ mục đã được kích hoạt.');
        }
        this.list();
      },
      error: (error: unknown) => {
        this.commandBusy.set(false);
        this.resetCommand();
        this.error.set(describeMachineProblem(error, 'Thao tác chưa được xác nhận. Tải lại danh sách trước khi thử lại.'));
      },
    });
  }

  canOperate(): boolean {
    // INDEX_READ is the existing Core view alias for machine.legal.index.release,
    // the exact permission used by the GET, build and activate handlers.
    return this.opened() && this.sameOrigin && this.canRead();
  }

  private resetCommand(): void {
    this.command.set(null);
    this.activeSnapshot.set(null);
    this.candidate.set(null);
    this.embeddingModel = '';
    this.reason = '';
  }

  label(value: string): string {
    return ({ STAGING: 'Chờ kích hoạt', ACTIVE: 'Đang sử dụng', RETIRED: 'Ngừng sử dụng' } as Record<string, string>)[value] ?? value;
  }
  canRead() {
    return this.session.views().some(view => view.id === 'AI_KNOWLEDGE_REVIEW' && view.actions.includes('INDEX_READ'));
  }
}
