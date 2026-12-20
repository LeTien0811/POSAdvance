import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthInterceptor } from '../../../../core/auth.interceptor';
import { NGXLogger } from '../../../../core/services/systems/logger.service';
import { PosCartApi } from './pos-cart.api';

describe('POS customer transport privacy', () => {
  it('retains the scoped request/409 while excluding names and phones from logs', () => {
    const logger = { debug: vi.fn(), error: vi.fn(), warn: vi.fn() };
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(withInterceptors([AuthInterceptor])), provideHttpClientTesting(),
      { provide: NGXLogger, useValue: logger },
    ] });
    const http = TestBed.inject(HttpTestingController);
    const client = TestBed.inject(PosCartApi);
    const details = { name: 'Customer PII Fixture', phone: '0900000999' };
    const payload = { storeId: 'store-qa', ...details };
    const result = { state: 'EXACT_MATCH', customers: [{ id: 'customer-qa', merchantId: 'merchant-qa', ...details }] };
    let found: unknown;
    client.lookupCustomer(payload.storeId, details).subscribe(response => found = response);
    const lookup = http.expectOne(request => request.url.endsWith('/api/v1/pos/customers/lookup'));
    expect(lookup.request.withCredentials).toBe(true);
    expect(lookup.request.body).toEqual(payload);
    lookup.flush(result);
    expect(found).toEqual(result);
    const conflict = { status: 'POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME', details: { savedName: 'Saved PII Fixture' } };
    let failure: unknown;
    client.resolveCustomerForDebt(payload.storeId, details).subscribe({ error: error => failure = error });
    const resolve = http.expectOne(request => request.url.endsWith('/api/v1/pos/customers/resolve-for-debt'));
    expect(resolve.request.body).toEqual(payload);
    resolve.flush(conflict, { status: 409, statusText: 'Conflict' });
    expect(failure).toMatchObject({ status: 409, error: conflict });
    const logs = JSON.stringify([...logger.debug.mock.calls, ...logger.error.mock.calls]);
    expect(logs).not.toMatch(/Customer PII Fixture|Saved PII Fixture|0900000999/);
    expect(logs).toContain('[redacted]');
    http.verify();
  });
});
