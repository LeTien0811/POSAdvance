import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SystemSessionService } from '../../../core/system-session.service';
import { LegalChunkPage, LegalDocRow, LegalReviewApi, LegalRevisionDetail } from './legal-review.api';
import { LegalReviewComponent } from './legal-review.component';

describe('Legal chunk review evidence', () => {
  let component: LegalReviewComponent;
  const api = {
    revisions: vi.fn(), revision: vi.fn(), chunks: vi.fn(), decide: vi.fn(),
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
    chunkDigest: currentDigest, embeddingStatus, sourceUrl: '',
    items: [{ chunkId: 'chunk-' + n, ordinal: n, text: 'Văn bản QA', charStart: 0,
      charEnd: 10, citationLabel: 'Điều 1', pageNumber: null }],
    pagination: { total: 2, offset: n - 1, limit: 1, hasNext: n === 1 },
  });

  beforeEach(() => {
    vi.resetAllMocks();
    api.revisions.mockReturnValue(of({ items: [revision], pagination: { offset: 0 } }));
    api.revision.mockReturnValue(of(revision));
    api.chunks.mockImplementation((_documentId, _revisionId, offset) => of(chunkPage(offset + 1)));
    api.decide.mockReturnValue(of({ ...revision, reviewStatus: 'APPROVED' }));
    TestBed.configureTestingModule({
      imports: [LegalReviewComponent],
      providers: [
        { provide: LegalReviewApi, useValue: api },
        { provide: SystemSessionService, useValue: { views: signal([
          { id: 'AI_KNOWLEDGE_REVIEW', actions: ['APPROVE_DOCUMENT'] },
        ]) } },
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
});
