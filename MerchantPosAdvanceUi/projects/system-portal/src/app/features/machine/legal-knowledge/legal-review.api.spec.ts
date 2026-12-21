import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { systemHttpInterceptor } from '../../../core/system-http.interceptor';
import { LEGAL_UPLOAD_SAME_ORIGIN } from './legal-knowledge.api';
import { availableLegalDecisions, LegalReviewApi, LegalRevisionDetail, safeLegalSourceUrl } from './legal-review.api';

describe('LegalReviewApi', () => {
  let http: HttpTestingController;
  let api: LegalReviewApi;
  const revision: LegalRevisionDetail = {
    documentId: 'document-1', revisionId: 'revision-1', revisionNo: 1,
    reviewStatus: 'PENDING_REVIEW', effectiveFrom: null, effectiveTo: null,
    sections: [], isCurrentActorCreator: false,
  };
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([systemHttpInterceptor])),
      provideHttpClientTesting(),
      { provide: LEGAL_UPLOAD_SAME_ORIGIN, useValue: true },
    ] });
    http = TestBed.inject(HttpTestingController);
    api = TestBed.inject(LegalReviewApi);
  });
  afterEach(() => http.verify());

  it('requests the real same-origin filtered review queue with System session', () => {
    api.documents('APPROVED', 15, '  fixture  ').subscribe();
    const req = http.expectOne(request => request.url === '/api/v1/legal-documents');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    expect(req.request.params.get('reviewStatus')).toBe('APPROVED');
    expect(req.request.params.get('offset')).toBe('15');
    expect(req.request.params.get('q')).toBe('fixture');
    req.flush({ data: { items: [], pagination: { limit: 15, offset: 15, hasNext: false } } });
  });

  it('fetches a same-origin page of exact review chunks with the System session', () => {
    api.chunks('document-1', 'revision-1', 15).subscribe();
    const req = http.expectOne(request =>
      request.url === '/api/v1/legal-documents/document-1/revisions/revision-1/chunks');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('offset')).toBe('15');
    expect(req.request.params.get('limit')).toBe('15');
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    req.flush({ data: { items: [], pagination: { total: 15, offset: 15, limit: 15, hasNext: false },
      chunkDigest: 'a'.repeat(64), embeddingStatus: 'PENDING', sourceUrl: '' } });
  });

  it('posts a trimmed question and expected digest to the exact revision over System same-origin', () => {
    const expectedChunkDigest = 'a'.repeat(64);
    api.testQuestion('document-1', 'revision-1', '  Hỏi thử  ', expectedChunkDigest).subscribe();
    const req = http.expectOne({ method: 'POST', url: '/api/v1/legal-documents/document-1/revisions/revision-1/test-question' });
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    expect(req.request.body).toEqual({ question: 'Hỏi thử', expectedChunkDigest });
    req.flush({ data: { outcome: 'INSUFFICIENT_EVIDENCE', answer: null, citations: [],
      chunkDigest: expectedChunkDigest, sourceUrl: '' } });
  });

  it('sends only one requested review decision, with no automatic publish', () => {
    api.decide('document-1', 'revision-1', 'APPROVE', ' checked ', 'a'.repeat(64)).subscribe();
    const req = http.expectOne({ method: 'POST', url: '/api/v1/legal-documents/document-1/revisions/revision-1/reviews' });
    expect(req.request.body).toEqual({ decision: 'APPROVE', note: 'checked', expectedChunkDigest: 'a'.repeat(64) });
    req.flush({ data: { ...revision, reviewStatus: 'APPROVED' } });
  });

  it('requires explicit backend eligibility to allow separate own approval and publication', () => {
    expect(availableLegalDecisions(revision)).toEqual(['APPROVE', 'REJECT']);
    expect(availableLegalDecisions({ ...revision, reviewStatus: 'APPROVED' })).toEqual(['PUBLISH']);
    expect(availableLegalDecisions({ ...revision, isCurrentActorCreator: true })).toEqual([]);
    expect(availableLegalDecisions({ ...revision, isCurrentActorCreator: true, ownerSelfReviewAllowed: true }))
      .toEqual(['APPROVE']);
    expect(availableLegalDecisions({ ...revision, reviewStatus: 'APPROVED', isCurrentActorCreator: true,
      ownerSelfReviewAllowed: true })).toEqual(['PUBLISH']);
    expect(availableLegalDecisions({ ...revision, isCurrentActorCreator: undefined,
      ownerSelfReviewAllowed: true })).toEqual([]);
    expect(availableLegalDecisions({ ...revision, reviewStatus: 'PUBLISHED' })).toEqual([]);
  });

  it('only links absolute HTTP(S) URLs without credentials', () => {
    expect(safeLegalSourceUrl('https://example.com/source')).toBe('https://example.com/source');
    expect(safeLegalSourceUrl('javascript:alert(1)')).toBeNull();
    expect(safeLegalSourceUrl('https://user:password@example.com')).toBeNull();
    expect(safeLegalSourceUrl('/internal')).toBeNull();
  });
});
