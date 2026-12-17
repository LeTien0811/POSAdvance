import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AiAssistantService } from './ai-assistant.service';

describe('AiAssistantService (Same-origin BFF relative URL contract)', () => {
  let service: AiAssistantService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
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

  it('calls relative same-origin /api/v1/runtime/availability when NG_APP_MACHINE_SERVICE_URL=same-origin', () => {
    expect(service.configured).toBe(true);
    service.refreshAvailability().subscribe();
    const req = httpMock.expectOne('/api/v1/runtime/availability');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBe(true);
    req.flush({ status: 'READY', message: 'OK' });
  });
});
