import { HttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { systemAuthGuard } from './system-auth.guard';

/**
 * Kiểm chứng guard System Portal (H-01), chưa chạy trong vòng này.
 * Bằng chứng membership lấy từ Backend, không suy từ JWT role.
 */
describe('systemAuthGuard', () => {
  let evidence: Observable<unknown>;
  let getCalls: number;

  beforeEach(() => {
    getCalls = 0;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: HttpClient, useValue: { get: () => { getCalls++; return evidence; } } },
      ],
    });
  });

  function resolve(): unknown {
    let result: unknown;
    TestBed.runInInjectionContext(() => {
      (systemAuthGuard({} as never, {} as never) as Observable<unknown>).subscribe(
        (value) => (result = value),
      );
    });
    return result;
  }

  function resolvedPath(): string {
    return TestBed.inject(Router).serializeUrl(resolve() as never);
  }

  it('cho qua actor có scope SYSTEM do Backend xác minh', () => {
    evidence = of({ membershipScope: 'SYSTEM', membershipType: 'SYSTEM_MANAGER' });
    expect(resolve()).toBe(true);
  });

  it('guard chạy lại dùng cache, không bắn lại /authorization/views', () => {
    evidence = of({ membershipScope: 'SYSTEM', membershipType: 'SYSTEM_MANAGER' });
    expect(resolve()).toBe(true);
    expect(resolve()).toBe(true);
    expect(getCalls).toBe(1);
  });

  it('chặn Merchant Member thuần khỏi layout quản trị', () => {
    evidence = of({ membershipScope: 'MERCHANT', membershipType: 'MERCHANT_STAFF' });
    expect(resolvedPath()).toBe('/forbidden');
  });

  it('thiếu bằng chứng nhận diện được thì chặn catalogue, không cho qua', () => {
    evidence = of({ views: [] });
    expect(resolvedPath()).toBe('/blocked-authorization');
  });

  it('endpoint bằng chứng chưa công bố (404) thì chặn catalogue', () => {
    evidence = throwError(() => ({ status: 404 }));
    expect(resolvedPath()).toBe('/blocked-authorization');
  });

  it('tài khoản khóa/đình chỉ sang trang thông báo riêng, kèm mốc hết hạn', () => {
    evidence = throwError(() => ({ status: 403, error: { status: 'ACCOUNT_LOCKED' } }));
    expect(resolvedPath()).toBe('/account-locked');
    evidence = throwError(() => ({
      status: 403,
      error: {
        status: 'ACCOUNT_SUSPENDED',
        details: { suspendedUntil: '2026-12-26T02:00:00Z' },
      },
    }));
    expect(resolvedPath()).toContain('/account-suspended');
    expect(resolvedPath()).toContain('until=');
  });

  it('tách biệt 401 sang login-required, 403 sang ACCESS_DENIED và 500 sang server-error', () => {
    evidence = throwError(() => ({ status: 401 }));
    expect(resolvedPath()).toBe('/login-required');
    evidence = throwError(() => ({ status: 403 }));
    expect(resolvedPath()).toBe('/forbidden');
    evidence = throwError(() => ({ status: 500 }));
    expect(resolvedPath()).toBe('/server-error');
  });
});
