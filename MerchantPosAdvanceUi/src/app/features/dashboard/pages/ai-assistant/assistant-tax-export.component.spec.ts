import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { AssistantTaxExportComponent } from './assistant-tax-export.component';

const path = '/api/v1/tax/aggregation/assistant-exports';

describe('Merchant assistant export card', () => {
  let context: WorkspaceRequestContext, http: HttpTestingController, card: AssistantTaxExportComponent;
  const ticket = { fileCode: 'synthetic-file-code', format: 'XLSX', fileName: 'bang-ke.xlsx' };
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [AssistantTaxExportComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), {
        provide: AuthorizationFacade,
        useValue: { ready: signal(true), subjectId: signal('owner'), membershipId: signal('member'),
          merchantId: signal('merchant'), can: () => true },
      }],
    });
    context = TestBed.inject(WorkspaceRequestContext);
    http = TestBed.inject(HttpTestingController);
    context.setContext('MERCHANT', 'merchant');
    const fixture = TestBed.createComponent(AssistantTaxExportComponent);
    fixture.detectChanges();
    card = fixture.componentInstance;
    card.toggle();
  });

  afterEach(() => http.verify());

  it('requires explicit supported format and valid period; server values only, separate authenticated download', () => {
    card.create(); http.expectNone(path);
    card.period.set('2026-13'); card.format.set('XLSX');
    card.create(); http.expectNone(path);
    card.period.set('2026-q4'); card.create();
    const post = http.expectOne(path);
    expect(post.request.method).toBe('POST');
    expect(post.request.withCredentials).toBe(true);
    expect(post.request.body).toEqual({ period: '2026-Q4', format: 'XLSX' });
    post.flush({...ticket, expiresAt: new Date(Date.now() + 60000).toISOString()});
    http.expectNone(path + '/' + ticket.fileCode);
    card.download();
    const get = http.expectOne(path + '/' + ticket.fileCode);
    expect(get.request.method).toBe('GET');
    expect(get.request.withCredentials).toBe(true);
    expect(get.request.responseType).toBe('blob');
    get.flush(new Blob([], {type: 'application/problem+json'}), {status: 404, statusText: 'Not found'});
    expect(card.ticket()).toBeNull();
    expect(card.error()).toContain('tạo lại tệp');
  });

  it('blocks unknown Store scope and permits a matching authorized Store without passing any tenant in the body', () => {
    context.setContext('STORE', 'store');
    card.period.set('2026-12'); card.format.set('DOCX'); card.create();
    expect(card.allowed()).toBe(false);
    expect(card.storeScope()).toBe(true);
    http.expectNone(path);
    context.syncResolvedStore('store');
    card.create();
    const request = http.expectOne(path);
    expect(request.request.body).toEqual({ period: '2026-12', format: 'DOCX' });
    request.flush({}, {status: 403, statusText: 'Forbidden'});
    expect(card.error()).toContain('không có quyền');
  });

  it('clears draft and cancels an in-flight export on workspace invalidation', () => {
    card.period.set('2026-12'); card.format.set('DOCX'); card.create();
    const request = http.expectOne(path);
    context.invalidateRequests();
    expect(request.cancelled).toBe(true);
    expect(card.period()).toBe('');
    expect(card.format()).toBe('');
    expect(card.ticket()).toBeNull();
  });
});
