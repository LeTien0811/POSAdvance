import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable, throwError } from 'rxjs';
import { LEGAL_UPLOAD_SAME_ORIGIN } from './legal-knowledge.api';

export type LegalDecision = 'APPROVE' | 'REJECT' | 'PUBLISH';
export type LegalReviewFilter = 'PENDING_REVIEW' | 'APPROVED' | 'ALL';
export interface ListPage<T> {
  readonly items: readonly T[];
  readonly pagination: { readonly offset: number; readonly limit: number; readonly hasNext: boolean; readonly total?: number };
}
export interface LegalDocRow {
  readonly documentId: string;
  readonly title: string;
  readonly documentNumber: string;
  readonly latestReviewStatus: string;
}
export interface LegalRevision {
  readonly documentId: string;
  readonly revisionId: string;
  readonly revisionNo: number;
  readonly reviewStatus: string;
  readonly effectiveFrom: string | null;
  readonly effectiveTo: string | null;
}
export interface LegalRevisionDetail extends LegalRevision {
  readonly sourceUrl?: string;
  readonly preview?: string;
  readonly previewMayBePartial?: boolean;
  readonly isCurrentActorCreator?: boolean;
  readonly ownerSelfReviewAllowed?: boolean;
  readonly sections: readonly {
    readonly sectionId: string;
    readonly citationLabel: string;
    readonly heading: string;
  }[];
}

export interface LegalReviewChunk {
  readonly chunkId: string;
  readonly ordinal: number;
  readonly text: string;
  readonly charStart: number;
  readonly charEnd: number;
  readonly citationLabel: string;
  readonly pageNumber: number | null;
}
export interface LegalChunkPage extends ListPage<LegalReviewChunk> {
  readonly chunkDigest: string | null;
  readonly qaQuestionEnabled?: boolean;
  readonly embeddingStatus: 'NOT_APPROVED' | 'PENDING' | 'READY';
  readonly sourceUrl: string;
}

export const LEGAL_TEST_QUESTION_MAX = 1000;

export interface LegalTestAnswer {
  readonly outcome: 'ANSWERED' | 'INSUFFICIENT_EVIDENCE';
  readonly answer: string | null;
  readonly citations: readonly Pick<LegalReviewChunk, 'chunkId' | 'ordinal' | 'text' | 'citationLabel' | 'pageNumber'>[];
  readonly sourceUrl: string;
  readonly chunkDigest: string;
}

interface Envelope<T> { readonly data: T; }

/** Four-eyes remains a backend decision, not a frontend grant. */
export function availableLegalDecisions(revision: LegalRevisionDetail): readonly LegalDecision[] {
  if (revision.isCurrentActorCreator === true && revision.ownerSelfReviewAllowed === true) {
    if (revision.reviewStatus === 'PENDING_REVIEW') return ['APPROVE'];
    return revision.reviewStatus === 'APPROVED' ? ['PUBLISH'] : [];
  }
  if (revision.isCurrentActorCreator !== false) return [];
  if (revision.reviewStatus === 'PENDING_REVIEW') return ['APPROVE', 'REJECT'];
  return revision.reviewStatus === 'APPROVED' ? ['PUBLISH'] : [];
}

export function safeLegalSourceUrl(value: string | undefined): string | null {
  if (!value) return null;
  try {
    const url = new URL(value);
    return ['https:', 'http:'].includes(url.protocol) && !url.username && !url.password
      ? url.href : null;
  } catch {
    return null;
  }
}

@Injectable({ providedIn: 'root' })
export class LegalReviewApi {
  private readonly http = inject(HttpClient);
  private readonly enabled = inject(LEGAL_UPLOAD_SAME_ORIGIN);
  private readonly base = '/api/v1/legal-documents';

  documents(status: LegalReviewFilter, offset: number, query = ''): Observable<ListPage<LegalDocRow>> {
    let params = new HttpParams().set('offset', offset).set('limit', 15);
    if (status !== 'ALL') params = params.set('reviewStatus', status);
    if (query.trim()) params = params.set('q', query.trim());
    return this.get(this.base, params);
  }

  revisions(docId: string, offset: number): Observable<ListPage<LegalRevision>> {
    return this.get(this.revisionPath(docId), new HttpParams().set('offset', offset).set('limit', 15));
  }

  revision(docId: string, revisionId: string, reviewPreview = false): Observable<LegalRevisionDetail> {
    return this.get(`${this.revisionPath(docId)}/${encodeURIComponent(revisionId)}`,
      reviewPreview ? new HttpParams().set('preview', 'review') : undefined);
  }

  chunks(docId: string, revisionId: string, offset = 0): Observable<LegalChunkPage> {
    return this.get(`${this.revisionPath(docId)}/${encodeURIComponent(revisionId)}/chunks`,
      new HttpParams().set('offset', offset).set('limit', 15));
  }

  testQuestion(docId: string, revisionId: string, question: string, expectedChunkDigest: string): Observable<LegalTestAnswer> {
    if (!this.enabled) return this.unavailable();
    return this.http.post<Envelope<LegalTestAnswer>>(
      `${this.revisionPath(docId)}/${encodeURIComponent(revisionId)}/test-question`,
      { question: question.trim(), expectedChunkDigest },
    ).pipe(map(response => response.data));
  }

  decide(docId: string, revisionId: string, decision: LegalDecision, note: string, expectedChunkDigest?: string): Observable<LegalRevision> {
    if (!this.enabled) return this.unavailable();
    if (decision === 'APPROVE' && !/^[0-9a-f]{64}$/.test(expectedChunkDigest ?? '')) {
      return throwError(() => new Error('Cần xác nhận đúng bộ đoạn văn đã đọc.'));
    }
    const body = decision === 'APPROVE'
      ? { decision, note: note.trim(), expectedChunkDigest }
      : { decision, note: note.trim() };
    return this.http.post<Envelope<LegalRevision>>(
      `${this.revisionPath(docId)}/${encodeURIComponent(revisionId)}/reviews`,
      body,
    ).pipe(map(response => response.data));
  }

  private get<T>(path: string, params?: HttpParams): Observable<T> {
    return this.enabled
      ? this.http.get<Envelope<T>>(path, { params }).pipe(map(response => response.data))
      : this.unavailable();
  }

  private revisionPath(docId: string): string {
    return `${this.base}/${encodeURIComponent(docId)}/revisions`;
  }

  private unavailable<T>(): Observable<T> {
    return throwError(() => new Error('Chưa cấu hình Gateway cùng origin để quản lý văn bản.'));
  }
}
