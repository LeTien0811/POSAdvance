import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../services/merchants/auth.service';
import { permissionGuard } from './auth.guard';
import { AuthorizationFacade } from '../authorization/authorization.facade';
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
          useValue: { activeMerchantId: () => 'merchant', merchantChoices: () => [] },
        },
        {
          provide: AuthorizationFacade,
          useValue: {
            ensureLoaded: () => of(null),
            canAccess: (policy: any) => evaluatePolicy(policy, codes, false, false),
          },
        },
      ],
    });
  });
  function resolve(url: string) {
    let result: any;
    TestBed.runInInjectionContext(() => {
      (permissionGuard({} as any, { url } as any) as any).subscribe(
        (value: any) => (result = value),
      );
    });
    return result;
  }

  it('permits a readable Product deep link and refuses independent Order creation', () => {
    codes.add(P.PRODUCT.READ);
    expect(resolve('/dashboard/products/list')).toBe(true);
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/orders/create'))).toBe(
      '/forbidden',
    );
  });

  it('prevents ordinary Staff overview even with a finance code and blocks unknown routes', () => {
    codes.add(P.FINANCE.VIEW);
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/overview'))).toBe('/forbidden');
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/not-implemented'))).toBe(
      '/forbidden',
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
    expect(TestBed.inject(Router).serializeUrl(resolve('/dashboard/staff/roles'))).toBe(
      '/dashboard',
    );
    expect(resolve('/dashboard')).toBe(true);
  });
});
