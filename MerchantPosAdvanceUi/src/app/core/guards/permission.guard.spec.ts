import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../services/merchants/auth.service';
import { permissionGuard } from './auth.guard';
import { AuthorizationFacade } from '../authorization/authorization.facade';
import { AuthzContextService } from '../authorization/authz-context.service';
import { evaluatePolicy } from '../authorization/authorization.model';
import { PERMISSIONS as P } from '../authorization/permissions';
describe('Permission child route guard', () => {
  const codes = new Set<string>();
  beforeEach(() => {
    codes.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: { activeMerchantId: () => 'merchant', merchantChoices: () => [], groupWorkspace: () => null, groupInfo: () => null },
        },
        {
          provide: AuthorizationFacade,
          useValue: {
            ensureLoaded: () => of({ merchantId: 'merchant' }),
            ready: () => true,
            context: { contextType: () => 'MERCHANT' },
            canAccess: (policy: any) => evaluatePolicy(policy, codes, false, false),
          },
        },
        {
          // WC-04: guard đọc denyReason từ AuthzContextService; thiếu
          // provider này service thật chưa bind trả UNRESOLVED mọi route.
          provide: AuthzContextService,
          useValue: {
            denyReason: (policy: any) =>
              evaluatePolicy(policy, codes, false, false) ? null : 'MISSING_PERMISSION',
          },
        },
      ],
    });
  });
  function resolve(url: string) {
    let result: any;
    TestBed.runInInjectionContext(() => {
      const decision = permissionGuard({} as any, { url } as any);
      if (typeof decision === 'object' && 'subscribe' in decision)
        decision.subscribe(value => result = value);
      else result = decision;
    });
    return result;
  }

  it('permits a readable Product deep link and refuses independent Order creation', () => {
    codes.add(P.PRODUCT.CATALOG);
    expect(resolve('/dashboard/products/list')).toBe(true);
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/orders/create'))).toBe(
      '/forbidden?reason=MISSING_PERMISSION',
    );
  });

  it('prevents ordinary Staff overview even with a finance code and blocks unknown routes', () => {
    codes.add(P.FINANCE.PAYMENT_DIRECTORY);
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/overview'))).toBe('/forbidden?reason=MISSING_PERMISSION');
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/not-implemented'))).toBe(
      '/forbidden?reason=MISSING_PERMISSION',
    );
  });

  it('allows workspace entry for explicit Store selection without a redirect loop', () => {
    expect(resolve('/dashboard')).toBe(true);
    expect(resolve('/dashboard/?selected=none')).toBe(true);
  });

  it('returns multi-Merchant deep links to the workspace picker until a Membership is selected', () => {
    Object.assign(TestBed.inject(AuthService), { activeMerchantId: () => null });
    Object.assign(TestBed.inject(AuthService), {
      merchantChoices: () => [{ merchantId: 'a' }, { merchantId: 'b' }],
    });
    Object.assign(TestBed.inject(AuthService), { groupInfo: () => ({ id: 'g', name: 'Group' }) });
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/staff/roles'))).toBe(
      '/dashboard/workspace',
    );
    expect(resolve('/dashboard')).toBe(true);
  });
});
