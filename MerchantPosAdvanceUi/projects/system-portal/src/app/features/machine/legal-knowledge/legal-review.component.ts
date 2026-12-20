import { SystemSessionService } from '../../../core/system-session.service';
import { Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { describeMachineProblem } from '@pos-advance/shared';
import { DialogModule } from 'primeng/dialog';
import { finalize, Observable, Subscription } from 'rxjs';
import {
  availableLegalDecisions, LegalChunkPage, LegalDecision, LegalDocRow, LegalReviewApi, LegalReviewFilter,
  LegalRevision, LegalRevisionDetail, ListPage, safeLegalSourceUrl,
} from './legal-review.api';

@Component({
  selector: 'app-legal-review',
  standalone: true,
  imports: [DialogModule, FormsModule],
  templateUrl: './legal-review.component.html',
  styleUrl: './legal-review.component.css',
})
export class LegalReviewComponent {
  private readonly session = inject(SystemSessionService);
  private readonly api = inject(LegalReviewApi);
  private readonly destroyRef = inject(DestroyRef);
  private read?: Subscription;
  private chunkRead?: Subscription;
  private visitedChunkIds = new Set<string>();
  private reviewedDigest = '';

  readonly changed = output<void>();
  readonly opened = signal(false);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly documents = signal<ListPage<LegalDocRow> | null>(null);
  readonly revisions = signal<ListPage<LegalRevision> | null>(null);
  readonly selectedDoc = signal<LegalDocRow | null>(null);
  readonly detail = signal<LegalRevisionDetail | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  readonly chunks = signal<LegalChunkPage | null>(null);
  readonly chunksLoading = signal(false);
  readonly chunksError = signal('');
  readonly allChunksViewed = signal(false);
  readonly acknowledged = signal(false);
  readonly pending = signal<LegalDecision | null>(null);
  filter: LegalReviewFilter = 'PENDING_REVIEW';
  query = '';
  note = '';
  readonly decisions = (revision: LegalRevisionDetail): readonly LegalDecision[] =>
    this.canReview() ? availableLegalDecisions(revision) : [];
  readonly sourceUrl = safeLegalSourceUrl;

  readonly decisionLabels: Record<LegalDecision, string> = {
    APPROVE: 'Duyệt nội dung', REJECT: 'Từ chối', PUBLISH: 'Công bố',
  };

  open(): void {
    this.opened.set(true);
    this.notice.set('');
    this.loadDocuments();
  }

  close(): void {
    if (this.saving()) return;
    this.read?.unsubscribe();
    this.resetChunks();
    this.opened.set(false);
    this.pending.set(null);
  }

  statusLabel(value: string): string {
    return ({
      PENDING_REVIEW: 'Chờ duyệt', APPROVED: 'Đã duyệt, chưa công bố',
      REJECTED: 'Đã từ chối', PUBLISHED: 'Đã công bố', DRAFT: 'Bản nháp',
      RETRACTION_PENDING: 'Chờ thu hồi', RETRACTED: 'Đã thu hồi',
    } as Record<string, string>)[value] ?? value;
  }

  loadDocuments(offset = 0): void {
    this.resetChunks();
    this.selectedDoc.set(null);
    this.detail.set(null);
    this.revisions.set(null);
    this.pending.set(null);
    this.documents.set(null);
    this.load(this.api.documents(this.filter, offset, this.query), page => this.documents.set(page));
  }

  loadRevisions(doc: LegalDocRow, offset = 0): void {
    this.resetChunks();
    this.selectedDoc.set(doc);
    this.detail.set(null);
    this.pending.set(null);
    this.revisions.set(null);
    this.load(this.api.revisions(doc.documentId, offset), page => this.revisions.set(page));
  }

  loadDetail(doc: LegalDocRow, revision: LegalRevision): void {
    this.resetChunks();
    this.detail.set(null);
    this.pending.set(null);
    this.load(this.api.revision(doc.documentId, revision.revisionId, this.canReview()), data => {
      this.detail.set(data);
      if (this.canReview()) this.loadChunks();
    });
  }

  canReview(): boolean {
    return this.session.views().some(view =>
      view.id === 'AI_KNOWLEDGE_REVIEW' && view.actions.includes('APPROVE_DOCUMENT'));
  }

  reloadChunks(): void {
    this.resetChunks();
    this.pending.set(null);
    this.loadChunks();
  }

  loadChunks(offset = 0): void {
    const doc = this.selectedDoc(), revision = this.detail();
    if (!doc || !revision || !this.canReview() || this.saving()) return;
    this.chunkRead?.unsubscribe();
    this.acknowledged.set(false);
    this.chunksError.set('');
    this.chunksLoading.set(true);
    this.chunkRead = this.api.chunks(doc.documentId, revision.revisionId, Math.max(0, offset)).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.chunksLoading.set(false)),
    ).subscribe({
      next: page => {
        const digest = page.chunkDigest ?? '';
        if (digest !== this.reviewedDigest) {
          const changed = Boolean(this.reviewedDigest);
          this.visitedChunkIds.clear();
          this.reviewedDigest = digest;
          this.pending.set(null);
          if (changed) this.notice.set('Nội dung đã thay đổi. Mở lại tất cả các đoạn trước khi duyệt.');
        }
        page.items.forEach(chunk => this.visitedChunkIds.add(chunk.chunkId));
        const total = page.pagination.total ?? 0;
        this.allChunksViewed.set(total > 0 && this.visitedChunkIds.size === total);
        this.chunks.set(page);
      },
      error: (error: unknown) => {
        this.resetChunks();
        this.pending.set(null);
        this.chunksError.set(describeMachineProblem(error, 'Không tải được các đoạn văn. Hãy tải lại trước khi duyệt.'));
      },
    });
  }

  canSubmitDecision(decision: LegalDecision): boolean {
    if (this.chunksLoading()) return false;
    if (decision === 'APPROVE') return this.allChunksViewed() && this.acknowledged()
      && /^[0-9a-f]{64}$/.test(this.reviewedDigest);
    if (decision === 'PUBLISH') return this.chunks()?.embeddingStatus === 'READY';
    return true;
  }

  private resetChunks(): void {
    this.chunkRead?.unsubscribe();
    this.visitedChunkIds.clear();
    this.reviewedDigest = '';
    this.allChunksViewed.set(false);
    this.acknowledged.set(false);
    this.chunks.set(null);
    this.chunksError.set('');
  }

  ask(decision: LegalDecision): void {
    if (this.saving()) return;
    this.note = '';
    this.acknowledged.set(false);
    this.error.set('');
    this.notice.set('');
    this.pending.set(decision);
  }

  confirm(): void {
    const doc = this.selectedDoc();
    const revision = this.detail();
    const decision = this.pending();
    if (!doc || !revision || !decision || this.saving()
      || !this.decisions(revision).includes(decision) || !this.canSubmitDecision(decision)) return;
    this.saving.set(true);
    this.error.set('');
    this.api.decide(doc.documentId, revision.revisionId, decision, this.note,
      decision === 'APPROVE' ? this.reviewedDigest : undefined).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.pending.set(null);
        this.notice.set(`${this.decisionLabels[decision]} thành công.`);
        this.changed.emit();
        this.loadRevisions(doc, this.revisions()?.pagination.offset ?? 0);
      },
      error: (error: unknown) => {
        this.resetChunks();
        this.pending.set(null);
        this.error.set(describeMachineProblem(error, 'Không lưu được quyết định duyệt. Tải lại các đoạn trước khi thử lại.'));
      },
    });
  }

  private load<T>(request: Observable<T>, publish: (result: T) => void): void {
    this.read?.unsubscribe();
    this.error.set('');
    this.loading.set(true);
    this.read = request.pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: publish,
      error: (error: unknown) => this.error.set(describeMachineProblem(error, 'Không tải được dữ liệu duyệt.')),
    });
  }
}
