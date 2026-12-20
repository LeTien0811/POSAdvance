import { HttpClient } from '@angular/common/http';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { describeMachineProblem } from '@pos-advance/shared';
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
  imports: [DialogModule, DatePipe, DecimalPipe],
  templateUrl: './legal-index-releases.component.html',
  styles: [`
    .index-list { width: 100%; border-collapse: collapse; }
    th, td { padding: .55rem; text-align: left; border-bottom: 1px solid var(--color-border-subtle); }
    nav { display: flex; gap: .5rem; margin-block-start: 1rem; }
    .no-chunks, [role=alert] { color: var(--color-error, #a12622); }
    .table-scroll { overflow-x: auto; }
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

  open() {
    if (!this.canRead()) return;
    this.opened.set(true);
    this.result.set(null);
    this.list();
  }
  list(offset = 0) {
    if (!this.opened() || !this.canRead() || this.busy()) return;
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
  label(value: string): string {
    return ({ STAGING: 'Chờ kích hoạt', ACTIVE: 'Đang sử dụng', RETIRED: 'Ngừng sử dụng' } as Record<string, string>)[value] ?? value;
  }
  private canRead() {
    return this.session.views().some(view => view.id === 'AI_KNOWLEDGE_REVIEW' && view.actions.includes('INDEX_READ'));
  }
}
