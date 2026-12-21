import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SystemSessionService, SystemViewAction } from '../../../core/system-session.service';
import { LegalChunkPage, LegalDocRow, LegalReviewApi, LegalRevisionDetail, LegalTestAnswer } from './legal-review.api';
import { LegalReviewComponent } from './legal-review.component';

describe('Legal chunk review evidence', () => {
  let component: LegalReviewComponent;
  const views = signal<readonly SystemViewAction[]>([]);
  const api = {
    revisions: vi.fn(), revision: vi.fn(), chunks: vi.fn(), decide: vi.fn(), testQuestion: vi.fn(),
  };
  const doc: LegalDocRow = {
    documentId: 'doc-1', title: 'Văn bản QA', documentNumber: 'QA-1', latestReviewStatus: 'PENDING_REVIEW',
  };
  const revision: LegalRevisionDetail = {
    documentId: 'doc-1', revisionId: 'rev-1', revisionNo: 1, reviewStatus: 'PENDING_REVIEW',
    effectiveFrom: null, effectiveTo: null, sections: [], isCurrentActorCreator: false,
  };
  const digest = 'a'.repeat(64);
  const chunkPage = (n: number, currentDigest = digest, embeddingStatus: LegalChunkPage['embeddingStatus'] = 'NOT_APPROVED'): LegalChunkPage => ({
    chunkDigest: currentDigest, embeddingStatus, sourceUrl: '', qaQuestionEnabled: true,
    items: [{ chunkId: 'chunk-' + n, ordinal: n, text: 'Văn bản QA', charStart: 0,
      charEnd: 10, citationLabel: 'Điều 1', pageNumber: null }],
    pagination: { total: 2, offset: n - 1, limit: 1, hasNext: n === 1 },
  });

  beforeEach(() => {
    vi.resetAllMocks();
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['APPROVE_DOCUMENT'] }]);
    api.revisions.mockReturnValue(of({ items: [revision], pagination: { offset: 0 } }));
    api.revision.mockReturnValue(of(revision));
    api.chunks.mockImplementation((_documentId, _revisionId, offset) => of(chunkPage(offset + 1)));
    api.decide.mockReturnValue(of({ ...revision, reviewStatus: 'APPROVED' }));
    TestBed.configureTestingModule({
      imports: [LegalReviewComponent],
      providers: [
        { provide: LegalReviewApi, useValue: api },
        { provide: SystemSessionService, useValue: { views } },
      ],
    });
    component = TestBed.createComponent(LegalReviewComponent).componentInstance;
    component.loadRevisions(doc);
    component.loadDetail(doc, revision);
  });

  it('requires viewing all pages and explicit acknowledgement and sends the matching digest', () => {
    component.ask('APPROVE');
    component.acknowledged.set(true);
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    component.loadChunks(1);
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    component.acknowledged.set(true);
    component.confirm();
    expect(api.decide).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', 'APPROVE', '', digest);
  });

  it('does not mix pages from different snapshots or retain approval when revisiting', () => {
    component.ask('APPROVE');
    api.chunks.mockReturnValueOnce(of(chunkPage(2, 'b'.repeat(64))));
    component.loadChunks(1);
    expect(component.pending()).toBeNull();
    expect(component.allChunksViewed()).toBe(false);
    component.loadDetail(doc, revision);
    expect(component.allChunksViewed()).toBe(false);
    expect(component.acknowledged()).toBe(false);
    expect(api.decide).not.toHaveBeenCalled();
  });

  it('lets a legal reader inspect their own pending upload without enabling AI or reading another upload', () => {
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['READ'] }]);
    const own = { ...revision, isCurrentActorCreator: true };
    api.chunks.mockClear();
    api.revision.mockReturnValueOnce(of(own));
    component.loadDetail(doc, own);
    expect(api.chunks).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', 0);
    expect(component.canTestQuestion()).toBe(false);
    api.revision.mockReturnValueOnce(of(revision));
    component.loadDetail(doc, revision);
    expect(api.chunks).toHaveBeenCalledOnce();
  });

  it('cannot publish until embedding is READY, and never submits it automatically', () => {
    const approved = { ...revision, reviewStatus: 'APPROVED' };
    api.revision.mockReturnValue(of(approved));
    api.chunks.mockReturnValueOnce(of(chunkPage(1, digest, 'PENDING')));
    component.loadDetail(doc, approved);
    component.ask('PUBLISH');
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    api.chunks.mockReturnValueOnce(of(chunkPage(1, digest, 'READY')));
    component.reloadChunks();
    expect(api.decide).not.toHaveBeenCalled();
    component.ask('PUBLISH');
    component.confirm();
    expect(api.decide).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', 'PUBLISH', '', undefined);
  });

  it('requires both a note and digest acknowledgment for own approval and does not auto-publish', () => {
    const own = { ...revision, isCurrentActorCreator: true, ownerSelfReviewAllowed: true };
    api.revision.mockReturnValueOnce(of(own));
    component.loadDetail(doc, own);
    component.loadChunks(1);
    component.ask('APPROVE');
    component.acknowledged.set(true);
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    component.note = 'Đã đối chiếu bản gốc';
    component.confirm();
    expect(api.decide).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', 'APPROVE', 'Đã đối chiếu bản gốc', digest);
  });

  it('requires note and READY for own publish, submitted separately', () => {
    const own = { ...revision, reviewStatus: 'APPROVED', isCurrentActorCreator: true, ownerSelfReviewAllowed: true };
    api.revision.mockReturnValueOnce(of(own));
    api.chunks.mockReturnValueOnce(of(chunkPage(1, digest, 'PENDING')));
    component.loadDetail(doc, own);
    component.ask('PUBLISH');
    component.note = 'Đã kiểm tra kết quả hỏi thử';
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    api.chunks.mockReturnValueOnce(of(chunkPage(1, digest, 'READY')));
    component.reloadChunks();
    component.ask('PUBLISH');
    component.confirm();
    expect(api.decide).not.toHaveBeenCalled();
    component.note = 'Đã kiểm tra kết quả hỏi thử';
    component.confirm();
    expect(api.decide).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', 'PUBLISH', 'Đã kiểm tra kết quả hỏi thử', undefined);
  });

  it('clears acknowledgment after a server conflict and does not transparently retry the decision', () => {
    component.loadChunks(1);
    component.ask('APPROVE');
    component.acknowledged.set(true);
    api.decide.mockReturnValueOnce(throwError(() => new Error('Conflict')));
    component.confirm();
    expect(component.allChunksViewed()).toBe(false);
    expect(component.acknowledged()).toBe(false);
    expect(component.pending()).toBeNull();
    component.confirm();
    expect(api.decide).toHaveBeenCalledOnce();
  });
  const enableQuestion = (page = chunkPage(1, digest, 'READY'), reviewStatus = 'APPROVED', isCurrentActorCreator = false) => {
    const current = { ...revision, reviewStatus, isCurrentActorCreator };
    api.revision.mockReturnValue(of(current));
    api.chunks.mockReturnValueOnce(of(page));
    component.loadDetail(doc, current);
  };
  const response: LegalTestAnswer = {
    chunkDigest: digest, outcome: 'ANSWERED', answer: 'Nội dung kiểm thử',
    citations: [{ chunkId: 'chunk-1', ordinal: 0, text: '<img src="bad">', citationLabel: 'Điều 1', pageNumber: 2 }],
    sourceUrl: 'https://example.test/document',
  };

  it('sends one question to the exact approved revision, without calling any review mutation', () => {
    enableQuestion();
    const pending = new Subject<LegalTestAnswer>();
    api.testQuestion.mockReturnValue(pending);
    component.editQuestion('  Quy định là gì?  ');
    component.testQuestion();
    component.testQuestion();
    expect(api.testQuestion).toHaveBeenCalledExactlyOnceWith('doc-1', 'rev-1', '  Quy định là gì?  ', digest);
    pending.next(response);
    pending.complete();
    expect(component.questionAnswer()).toEqual(response);
    expect(api.decide).not.toHaveBeenCalled();
  });

  it.each([
    [chunkPage(1, digest, 'PENDING'), 'APPROVED'],
    [chunkPage(1, digest, 'READY'), 'PUBLISHED'],
    [{ ...chunkPage(1, digest, 'READY'), qaQuestionEnabled: false }, 'APPROVED'],
  ] as const)('does not submit if approval, vectors or environment flag is missing', (page, status) => {
    enableQuestion(page, status);
    component.editQuestion('Hỏi thử');
    component.testQuestion();
    expect(api.testQuestion).not.toHaveBeenCalled();
  });

  it('rejects blank or oversized questions and mismatching snapshot replies', () => {
    enableQuestion();
    component.editQuestion('  ');
    component.testQuestion();
    component.editQuestion('x'.repeat(1001));
    component.testQuestion();
    expect(api.testQuestion).not.toHaveBeenCalled();
    component.editQuestion('Hỏi thử');
    api.testQuestion.mockReturnValue(of({ ...response, chunkDigest: 'b'.repeat(64) }));
    component.testQuestion();
    expect(component.questionAnswer()).toBeNull();
    expect(component.questionError()).toContain('không còn khớp');
  });

  it('ignores a late result after cancel or review navigation', () => {
    enableQuestion();
    const pending = new Subject<LegalTestAnswer>();
    api.testQuestion.mockReturnValue(pending);
    component.editQuestion('Hỏi thử');
    component.testQuestion();
    component.cancelQuestion();
    pending.next(response);
    expect(component.questionAnswer()).toBeNull();
    expect(component.questionBusy()).toBe(false);
    component.testQuestion();
    component.loadRevisions(doc);
    pending.next(response);
    expect(component.question()).toBe('');
    expect(component.questionAnswer()).toBeNull();
  });

  it('allows a reader with approved chunk evidence to ask, not to review; requires backend evidence', () => {
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['READ'] }]);
    enableQuestion(undefined, 'APPROVED', true);
    component.editQuestion('Đọc tài liệu mình nạp');
    api.testQuestion.mockReturnValue(of(response));
    component.testQuestion();
    expect(api.testQuestion).toHaveBeenCalledOnce();
    expect(component.decisions(revision)).toEqual([]);

    api.chunks.mockReturnValueOnce(throwError(() => new Error('Forbidden')));
    component.reloadChunks();
    component.editQuestion('Đọc tài liệu không được xem');
    component.testQuestion();
    expect(api.testQuestion).toHaveBeenCalledOnce();
    expect(component.questionAnswer()).toBeNull();
  });

  it('shows the insufficient evidence outcome without creating a review mutation', () => {
    enableQuestion();
    const insufficient = { ...response, answer: null, outcome: 'INSUFFICIENT_EVIDENCE', citations: [] };
    api.testQuestion.mockReturnValue(of(insufficient));
    component.editQuestion('Câu hỏi ngoài tài liệu');
    component.testQuestion();
    expect(component.questionAnswer()).toEqual(insufficient);
    expect(api.decide).not.toHaveBeenCalled();
  });
});
