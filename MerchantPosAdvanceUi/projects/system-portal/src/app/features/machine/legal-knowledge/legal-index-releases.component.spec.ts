import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { systemHttpInterceptor } from '../../../core/system-http.interceptor';
import { SystemSessionService, SystemViewAction } from '../../../core/system-session.service';
import { LegalIndexReleasesComponent } from './legal-index-releases.component';
import { LEGAL_UPLOAD_SAME_ORIGIN } from './legal-knowledge.api';

describe('Legal Index Releases: read-only staging visibility', () => {
  const views = signal<readonly SystemViewAction[]>([]);
  let page: LegalIndexReleasesComponent;
  let http: HttpTestingController;
  beforeEach(() => {
    views.set([]);
    TestBed.configureTestingModule({
      imports: [LegalIndexReleasesComponent],
      providers: [
        provideHttpClient(withInterceptors([systemHttpInterceptor])),
        provideHttpClientTesting(),
        { provide: LEGAL_UPLOAD_SAME_ORIGIN, useValue: true },
        { provide: SystemSessionService, useValue: { views } },
      ],
    });
    page = TestBed.createComponent(LegalIndexReleasesComponent).componentInstance;
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('does not issue a read when the session does not contain the exact action', () => {
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['READ'] }]);
    page.open();
    expect(page.opened()).toBe(false);
    http.expectNone(request => request.url === '/api/v1/legal-index-releases');
  });
  it('lists staging and chunk counts via a same-origin system GET without mutation', () => {
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['INDEX_READ'] }]);
    page.open();
    const req = http.expectOne(request => request.url === '/api/v1/legal-index-releases');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    req.flush({ data: {
      items: [{ releaseId: 'release-1', status: 'STAGING', chunkCount: 0, embeddingModel: 'bge-m3', activatedAt: null }],
      pagination: { limit: 15, offset: 0, hasNext: false },
    } });
    expect(page.result()?.items[0]?.chunkCount).toBe(0);
    expect(page.label('STAGING')).toBe('Chờ kích hoạt');
  });
});
