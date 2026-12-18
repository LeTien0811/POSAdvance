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
    expect(await firstValueFrom(run('/dashboard/orders'))).toBeFalse();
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

  it('đủ quyền cho qua', async () => {
    setup(readyFacade(() => of({})), { denyReason: () => null });
    expect(await firstValueFrom(run('/dashboard/orders'))).toBeTrue();
  });
});
