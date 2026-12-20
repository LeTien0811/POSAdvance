import { TestBed } from '@angular/core/testing';
import { Router, UrlTree } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError, firstValueFrom, Observable } from 'rxjs';
import { permissionGuard } from './auth.guard';
import { AuthorizationFacade } from '../authorization/authorization.facade';
import { AuthzContextService } from '../authorization/authz-context.service';
import { AuthService } from '../services/merchants/auth.service';

describe('permissionGuard (WC-04)', () => {
  const routerStub = {
    createUrlTree: (commands: string[], extras?: any) =>
      ({ commands, queryParams: extras?.queryParams } as unknown as UrlTree),
  };
  const authStub = {
    activeMerchantId: signal('m1'),
    groupWorkspace: signal(null),
    groupInfo: signal(null),
    sessionStatus: signal('AUTHENTICATED'),
    verifySession: () => of(true),
  };

  function setup(facade: any, authz: any) {
    TestBed.configureTestingModule({
      providers: [
        { provide: Router, useValue: routerStub },
        { provide: AuthService, useValue: authStub },
        { provide: AuthorizationFacade, useValue: facade },
        { provide: AuthzContextService, useValue: authz },
      ],
    });
  }

  function run(url: string) {
    return TestBed.runInInjectionContext(() =>
      permissionGuard({} as any, { url } as any),
    ) as Observable<any>;
  }

  const readyFacade = (ensureLoaded: () => Observable<any>) => ({
    ensureLoaded,
    ready: signal(true),
    context: { contextType: signal('GROUP') },
  });

  it('REVOKED trả false, không điều hướng chồng modal', async () => {
    setup(
      readyFacade(() => throwError(() => ({ status: 403, error: { status: 'WORKSPACE_CONTEXT_REVOKED' } }))),
      { denyReason: () => null },
    );
    expect(await firstValueFrom(run('/dashboard/orders'))).toBe(false);
  });

  it('ba lý do chặn truyền qua queryParams reason', async () => {
    for (const reason of ['UNRESOLVED', 'WRONG_CONTEXT', 'MISSING_PERMISSION']) {
      TestBed.resetTestingModule();
      setup(readyFacade(() => of({})), { denyReason: () => reason });
      const result: any = await firstValueFrom(run('/dashboard/orders'));
      expect(result.commands).toEqual(['/forbidden']);
      expect(result.queryParams).toEqual({ reason });
    }
  });

  it('mở riêng màn chọn Điểm POS khi ngữ cảnh Merchant đã xác minh cho phép STORE', async () => {
    setup({
      ensureLoaded: () => of({ workingContext: { contextType: 'MERCHANT', allowedContextTypes: ['STORE'] } }),
      ready: signal(true),
      context: { contextType: signal('MERCHANT') },
    }, { denyReason: (policy: { unsupported?: boolean }) => policy.unsupported ? 'MISSING_PERMISSION' : null });
    expect(await firstValueFrom(run('/dashboard/pos'))).toBe(true);
    expect(await firstValueFrom(run('/dashboard/pos/other'))).toMatchObject({ commands: ['/forbidden'] });
  });

  it('không bỏ qua thiếu POS_OPERATION tại Điểm đã chọn', async () => {
    setup({
      ensureLoaded: () => of({ workingContext: { contextType: 'STORE', allowedContextTypes: ['STORE'] } }),
      ready: signal(true),
      context: { contextType: signal('STORE') },
    }, { denyReason: () => 'MISSING_PERMISSION' });
    expect(await firstValueFrom(run('/dashboard/pos'))).toMatchObject({
      commands: ['/forbidden'], queryParams: { reason: 'MISSING_PERMISSION' },
    });
  });

  it('đủ quyền cho qua', async () => {
    setup(readyFacade(() => of({})), { denyReason: () => null });
    expect(await firstValueFrom(run('/dashboard/orders'))).toBe(true);
  });

  it('GROUP context chưa chọn Merchant vẫn vào route quản trị, không kẹt workspace', async () => {
    authStub.activeMerchantId.set(null as any);
    authStub.groupInfo.set({ id: 'g1', name: 'Group' } as any);
    try {
      setup(readyFacade(() => of({})), { denyReason: () => null });
      expect(await firstValueFrom(run('/dashboard/products/list'))).toBe(true);
      expect(await firstValueFrom(run('/dashboard/staff/roles'))).toBe(true);
    } finally {
      authStub.activeMerchantId.set('m1');
      authStub.groupInfo.set(null);
    }
  });

  it('chưa chọn Merchant và ngữ cảnh không phải GROUP thì quay về workspace chọn nơi quản lý', async () => {
    authStub.activeMerchantId.set(null as any);
    authStub.groupInfo.set({ id: 'g1', name: 'Group' } as any);
    try {
      setup(
        {
          ensureLoaded: () => of({}),
          ready: signal(true),
          context: { contextType: signal('MERCHANT') },
        },
        { denyReason: () => null },
      );
      const result: any = await firstValueFrom(run('/dashboard/products/list'));
      expect(result.commands).toEqual(['/dashboard/workspace']);
    } finally {
      authStub.activeMerchantId.set('m1');
      authStub.groupInfo.set(null);
    }
  });
});
