import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { SILENT_AUTH_CHECK } from '../../auth-http-context';
import { ApiService } from '../systems/api.service';
import { TaxProfileService } from './tax-profile.service';

describe('Tax configuration API contract (TAX-UNLOCK-1)', () => {
  function service(api: Record<string, ReturnType<typeof vi.fn>>) {
    TestBed.configureTestingModule({
      providers: [{ provide: ApiService, useValue: api }],
    });
    return TestBed.inject(TaxProfileService);
  }

  it('current trả configured=false khi chưa cấu hình, gọi silent không toast', () => {
    const get = vi.fn().mockReturnValue(
      of({ success: true, data: { configured: false, calculationMethod: null, merchantId: 'merchant-1' } }),
    );
    let result: unknown;
    service({ get }).current().subscribe((r) => (result = r));
    expect(result).toEqual({ configured: false, merchantId: 'merchant-1', configuration: null });
    expect(get).toHaveBeenCalledWith(
      '/api/v1/tax/profiles/current',
      {},
      undefined,
      { silent: true },
    );
  });

  it('current bóc cấu hình đang áp dụng kèm kỳ kê khai', () => {
    const configuration = {
      calculationMethod: 'CREDIT_METHOD',
      filingPeriod: 'QUARTERLY',
      effectiveFrom: '2026-12-20T00:00:00Z',
      posSellingEnabled: true,
    };
    const get = vi
      .fn()
      .mockReturnValue(of({ success: true, data: { configured: true, merchantId: 'merchant-1', ...configuration } }));
    let result: { configured: boolean; configuration: unknown } | undefined;
    service({ get }).current().subscribe((r) => (result = r));
    expect(result?.configured).toBe(true);
    expect(result?.configuration).toMatchObject({ ...configuration, merchantId: 'merchant-1' });
  });

  it('saveConfiguration POST /configuration, giữ Idempotency-Key, effectiveFrom null là áp dụng ngay, không effectiveTo', () => {
    const post = vi.fn().mockReturnValue(
      of({
        success: true,
        data: {
          calculationMethod: 'CREDIT_METHOD',
          filingPeriod: 'QUARTERLY',
          effectiveFrom: '2026-12-20T00:00:00Z',
        },
      }),
    );
    const request = {
      calculationMethod: 'CREDIT_METHOD' as const,
      filingPeriod: 'QUARTERLY' as const,
      effectiveFrom: null,
    };
    let saved: { filingPeriod: string | null } | undefined;
    service({ post })
      .saveConfiguration(request, 'same-key')
      .subscribe((r) => (saved = r));
    expect(saved?.filingPeriod).toBe('QUARTERLY');
    const [url, body, headers, options] = post.mock.calls[0];
    expect(url).toBe('/api/v1/tax/profiles/configuration');
    expect(body).toEqual(request);
    expect(body).not.toHaveProperty('effectiveTo');
    expect(headers.get('Idempotency-Key')).toBe('same-key');
    expect(options.context.get(SILENT_AUTH_CHECK)).toBe(true);
  });

  it('saveConfiguration hẹn tương lai gửi effectiveFrom ISO', () => {
    const post = vi.fn().mockReturnValue(of({ success: true, data: {} }));
    service({ post })
      .saveConfiguration(
        {
          calculationMethod: 'DIRECT_METHOD',
          filingPeriod: 'MONTHLY',
          directTaxBasis: 'TURNOVER',
          effectiveFrom: '2027-01-01T00:00:00.000Z',
        },
        'future-key',
      )
      .subscribe();
    expect(post.mock.calls[0][1].effectiveFrom).toBe('2027-01-01T00:00:00.000Z');
    expect(post.mock.calls[0][1]).not.toHaveProperty('effectiveTo');
  });

  it('lỗi HTTP giữ nguyên để trang phân loại mạng/4xx/5xx', () => {
    const httpError = {
      status: 422,
      error: { status: 'TAX_DIRECT_BASIS_REQUIRED' },
    };
    const post = vi.fn().mockReturnValue(throwError(() => httpError));
    let caught: unknown;
    service({ post })
      .saveConfiguration(
        {
          calculationMethod: 'DIRECT_METHOD',
          filingPeriod: 'MONTHLY',
          effectiveFrom: null,
        },
        'key',
      )
      .subscribe({ error: (e) => (caught = e) });
    expect(caught).toBe(httpError);
  });

  it('history bóc wrapper và gọi silent', () => {
    const get = vi
      .fn()
      .mockReturnValue(of({ success: true, data: { content: [], totalElements: 0 } }));
    let total = -1;
    service({ get })
      .history(0, 10)
      .subscribe((r) => (total = r.totalElements));
    expect(total).toBe(0);
    expect(get).toHaveBeenCalledWith(
      '/api/v1/tax/profiles',
      { page: 0, size: 10 },
      undefined,
      { silent: true },
    );
  });
});
