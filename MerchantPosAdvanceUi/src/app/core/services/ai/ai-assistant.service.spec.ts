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

  it('calls relative same-origin /api/v1/runtime/availability when NG_APP_MACHINE_SERVICE_URL=same-origin', () => {
    expect(service.configured).toBe(true);
    service.refreshAvailability().subscribe();
    const req = httpMock.expectOne('/api/v1/runtime/availability');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBe(true);
    req.flush({ status: 'READY', message: 'OK' });
  });
});
