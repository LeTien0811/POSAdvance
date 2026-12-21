import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { systemHttpInterceptor } from '../../../core/system-http.interceptor';
import { SystemSessionService, SystemViewAction } from '../../../core/system-session.service';
import { LegalIndexReleasesComponent } from './legal-index-releases.component';
import { LEGAL_UPLOAD_SAME_ORIGIN } from './legal-knowledge.api';

describe('Legal Index Releases: explicit staging and activation', () => {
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
  const base = '/api/v1/legal-index-releases';
  const staging = { releaseId: 'r-staging', status: 'STAGING', chunkCount: 7, embeddingModel: 'bge-m3', activatedAt: null };
  const active = { ...staging, releaseId: 'r-active', status: 'ACTIVE' };
  const list = (items: Array<typeof staging>) => ({ data: { items, pagination: { limit: 15, offset: 0, hasNext: false } } });
  const openList = (items: Array<typeof staging> = [staging]) => {
    views.set([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['INDEX_READ'] }]);
    page.open();
    http.expectOne(request => request.url === base && request.method === 'GET').flush(list(items));
  };

  it('requires an explicit model and only builds STAGING; does not activate automatically', () => {
    openList([]);
    page.askBuild();
    page.confirm();
    http.expectNone(request => request.method === 'POST');
    page.embeddingModel = ' bge-m3 ';
    page.confirm();
    const req = http.expectOne({ method: 'POST', url: base });
    expect(req.request.body).toEqual({ embeddingModel: 'bge-m3' });
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    req.flush({ data: staging });
    http.expectOne(request => request.method === 'GET' && request.url === base).flush(list([staging]));
    http.expectNone(request => request.url.endsWith('/activate'));
    expect(page.notice()).toContain('Chưa đổi chỉ mục');
  });

  it('checks current active separately, waits for reason and sends the exact expected active id', () => {
    openList();
    page.askActivate(page.result()!.items[0]);
    page.confirm();
    http.expectNone(request => request.method === 'POST');
    http.expectOne(request => request.url === base && request.params.get('status') === 'ACTIVE').flush(list([active]));
    page.confirm();
    http.expectNone(request => request.method === 'POST');
    page.reason = ' Đã đối soát.';
    page.confirm();
    const req = http.expectOne({ method: 'POST', url: base + '/r-staging/activate' });
    expect(req.request.body).toEqual({ expectedCurrentReleaseId: 'r-active', reason: 'Đã đối soát.' });
    req.flush({ data: { ...staging, status: 'ACTIVE' } });
    http.expectOne(request => request.url === base && request.method === 'GET').flush(list([active]));
    expect(page.notice()).toContain('đã được kích hoạt');
  });

  it('does not activate empty staging and never resubmits a version conflict automatically', () => {
    openList([{ ...staging, chunkCount: 0 }, staging]);
    page.askActivate(page.result()!.items[0]);
    http.expectNone(request => request.params.has('status'));
    page.askActivate(page.result()!.items[1]);
    http.expectOne(request => request.params.get('status') === 'ACTIVE').flush(list([]));
    page.reason = 'Sẵn sàng';
    page.confirm();
    const req = http.expectOne({ method: 'POST', url: base + '/r-staging/activate' });
    expect(req.request.body.expectedCurrentReleaseId).toBeNull();
    req.flush({ code: 'RELEASE_VERSION_CONFLICT' }, { status: 412, statusText: 'Precondition Failed' });
    page.confirm();
    http.expectNone(request => request.method === 'POST');
    expect(page.error()).not.toBe('');
  });
});
