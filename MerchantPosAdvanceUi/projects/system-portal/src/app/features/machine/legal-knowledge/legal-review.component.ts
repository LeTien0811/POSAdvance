import { SystemSessionService } from '../../../core/system-session.service';
import { Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { describeMachineProblem } from '@pos-advance/shared';
import { DialogModule } from 'primeng/dialog';
import { finalize, Observable, Subscription } from 'rxjs';
import {
  availableLegalDecisions, LegalDecision, LegalDocRow, LegalReviewApi, LegalReviewFilter,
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
    this.selectedDoc.set(null);
    this.detail.set(null);
    this.revisions.set(null);
    this.pending.set(null);
    this.documents.set(null);
    this.load(this.api.documents(this.filter, offset, this.query), page => this.documents.set(page));
  }

  loadRevisions(doc: LegalDocRow, offset = 0): void {
    this.selectedDoc.set(doc);
    this.detail.set(null);
    this.pending.set(null);
    this.revisions.set(null);
    this.load(this.api.revisions(doc.documentId, offset), page => this.revisions.set(page));
  }

  loadDetail(doc: LegalDocRow, revision: LegalRevision): void {
    this.detail.set(null);
    this.pending.set(null);
    this.load(this.api.revision(doc.documentId, revision.revisionId, this.canReview()), data => this.detail.set(data));
  }

  private canReview(): boolean {
    return this.session.views().some(view =>
      view.id === 'AI_KNOWLEDGE_REVIEW' && view.actions.includes('APPROVE_DOCUMENT'));
  }

  ask(decision: LegalDecision): void {
    if (this.saving()) return;
    this.note = '';
    this.error.set('');
    this.notice.set('');
    this.pending.set(decision);
  }

  confirm(): void {
    const doc = this.selectedDoc();
    const revision = this.detail();
    const decision = this.pending();
    if (!doc || !revision || !decision || this.saving()
      || !this.decisions(revision).includes(decision)) return;
    this.saving.set(true);
    this.error.set('');
    this.api.decide(doc.documentId, revision.revisionId, decision, this.note).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.pending.set(null);
        this.notice.set(`${this.decisionLabels[decision]} thành công.`);
        this.changed.emit();
        this.loadRevisions(doc, this.revisions()?.pagination.offset ?? 0);
      },
      error: (error: unknown) => this.error.set(describeMachineProblem(error, 'Không lưu được quyết định duyệt.')),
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
