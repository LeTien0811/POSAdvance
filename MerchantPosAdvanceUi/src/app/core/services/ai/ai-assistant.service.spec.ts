import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AI_MACHINE_SERVICE_URL, AiAssistantService, MachineServiceNotConfiguredError } from './ai-assistant.service';

describe('AiAssistantService (Same-origin BFF relative URL contract)', () => {
  let service: AiAssistantService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AI_MACHINE_SERVICE_URL, useValue: 'same-origin' },
      ],
    });
    service = TestBed.inject(AiAssistantService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('decodes canonical list and retrieves completed result', () => {
    service.loadConversations().subscribe(items => expect(items.length).toBe(1));
    httpMock.expectOne('/api/v1/conversations').flush({data: {items: [{conversationId: 'c1'}], pagination: {hasNext: false}}});
    service.requestResult('r1').subscribe(result => expect(result.answer).toBe('Hello'));
    httpMock.expectOne('/api/v1/ai/requests/r1/result').flush({data: {requestId: 'r1', status: 'COMPLETED', answer: 'Hello', citations: []}});
  });

  it('loads conversations and messages independently', () => {
    service.loadConversations().subscribe();
    service.loadMessages('c1').subscribe();
    httpMock.expectOne('/api/v1/conversations/c1/messages').flush({data: {items: [{messageId: 'm1'}]}});
    httpMock.expectOne('/api/v1/conversations').flush({data: {items: [{conversationId: 'c1'}]}});
    expect(service.conversations().length).toBe(1);
    expect(service.messages().length).toBe(1);
    expect(service.loading()).toBe(false);
  });

  it('ignores stale messages after clear or switching context', () => {
    service.loadMessages('old').subscribe();
    service.clearMessages();
    httpMock.expectOne('/api/v1/conversations/old/messages').flush({data: {items: [{messageId: 'old'}]}});
    expect(service.messages().length).toBe(0);
    service.refreshAvailability().subscribe();
    service.clear();
    httpMock.expectOne('/api/v1/runtime/availability').flush({status: 'READY'});
    expect(service.availability()).toBeNull();
  });

  it('preserves explicit string idempotency key for conversation retries', () => {
    const conversationKey: string = 'stable-conversation-key';
    for (let attempt = 0; attempt < 2; attempt++) {
      service.createConversation('Hello', conversationKey).subscribe();
      const req = httpMock.expectOne('/api/v1/conversations');
      expect(req.request.headers.get('Idempotency-Key')).toBe(conversationKey);
      expect(req.request.body.purpose).toBe('CHAT');
      req.flush({data: {conversationId: 'c1'}});
    }
  });

  it('preserves explicit string idempotency key for submit retries', () => {
    const draft: { key: string } = { key: 'stable-key' };
    for (let attempt = 0; attempt < 2; attempt++) {
      service.submitRequest('Hello', 'c1', draft.key).subscribe();
      const req = httpMock.expectOne('/api/v1/ai/requests');
      expect(req.request.headers.get('Idempotency-Key')).toBe(draft.key);
      expect(req.request.body.requestType).toBe('CHAT');
      expect(req.request.body.conversationId).toBe('c1');
      req.flush({data: {requestId: 'r1', status: 'GPU_READY'}});
    }
  });

  it('requires explicit TAX_RAG capability and a persisted conversation before posting', () => {
    const errors: unknown[] = [];
    service.submitRequest('Tra cứu', 'c1', 'id', 'TAX_RAG').subscribe({ error: (error) => errors.push(error) });
    httpMock.expectNone('/api/v1/ai/requests');
    service.refreshAvailability().subscribe();
    httpMock.expectOne('/api/v1/runtime/availability').flush({ data: {
      status: 'READY', label: 'Sẵn sàng', lastHeartbeatAt: null, asOf: '2026-12-18T00:00:00Z',
      capabilities: { taxRag: true },
    } });
    expect(service.ragAvailable()).toBe(true);
    service.submitRequest('Tra cứu', undefined, 'id', 'TAX_RAG').subscribe({ error: (error) => errors.push(error) });
    expect(errors).toHaveLength(2);
    httpMock.expectNone('/api/v1/ai/requests');
    service.submitRequest('Tra cứu', 'c1', 'id', 'TAX_RAG').subscribe();
    const request = httpMock.expectOne('/api/v1/ai/requests');
    expect(request.request.body).toEqual({ prompt: 'Tra cứu', conversationId: 'c1', requestType: 'TAX_RAG' });
    expect(request.request.headers.get('Idempotency-Key')).toBe('id');
    request.flush({ data: { requestId: 'r1' } });
    service.refreshAvailability().subscribe({ error: () => {} });
    httpMock.expectOne('/api/v1/runtime/availability').flush({}, { status: 503, statusText: 'Unavailable' });
    expect(service.ragAvailable()).toBe(false);
  });

  it('calls relative same-origin /api/v1/runtime/availability with explicit same-origin configuration', () => {
    expect(service.configured).toBe(true);
    service.refreshAvailability().subscribe();
    const req = httpMock.expectOne('/api/v1/runtime/availability');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBe(true);
    req.flush({ data: { status: 'READY', label: 'AI đang sẵn sàng', lastHeartbeatAt: null, asOf: '2026-12-18T00:00:00Z' } });
    expect(service.availability()?.status).toBe('READY');
  });
});


describe('AiAssistantService (missing Machine Service configuration)', () => {
  let service: AiAssistantService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AI_MACHINE_SERVICE_URL, useValue: '   ' },
      ],
    });
    service = TestBed.inject(AiAssistantService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('rejects reads through Observable errors without issuing HTTP or setting loading', () => {
    expect(service.configured).toBe(false);
    const errors: unknown[] = [];
    service.loadConversations().subscribe({ error: error => errors.push(error) });
    service.refreshAvailability().subscribe({ error: error => errors.push(error) });
    service.loadMessages('c1').subscribe({ error: error => errors.push(error) });
    service.listRequests().subscribe({ error: error => errors.push(error) });
    service.requestStatus('r1').subscribe({ error: error => errors.push(error) });
    service.requestResult('r1').subscribe({ error: error => errors.push(error) });
    expect(errors.length).toBe(6);
    expect(errors.every(error => error instanceof MachineServiceNotConfiguredError)).toBe(true);
    expect(service.loading()).toBe(false);
    expect(service.availability()).toBeNull();
    httpMock.expectNone(() => true);
  });

  it('rejects writes without HTTP when the backend has not been configured', () => {
    const errors: unknown[] = [];
    service.createConversation('Hello', 'conversation-key').subscribe({ error: error => errors.push(error) });
    service.submitRequest('Hello', 'c1', 'request-key').subscribe({ error: error => errors.push(error) });
    service.cancelRequest({
      requestId: 'r1', status: 'GPU_READY', requestType: 'CHAT', version: 1,
      statusUrl: '/api/v1/ai/requests/r1', errorCode: null, createdAt: '2026-12-18T00:00:00Z',
    }).subscribe({ error: error => errors.push(error) });
    expect(errors.length).toBe(3);
    expect(errors.every(error => error instanceof MachineServiceNotConfiguredError)).toBe(true);
    httpMock.expectNone(() => true);
  });
});
