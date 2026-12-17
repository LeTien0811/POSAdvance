import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { StoreContextService } from './store-context.service';
import { AuthService } from './auth.service';
import { WorkspaceAuthorization } from '../../authorization/authorization.model';

describe('StoreContextService.getScope (DEC-QA-UI-09)', () => {
  let service: StoreContextService;
  const snapshot = (patch: Partial<WorkspaceAuthorization>): WorkspaceAuthorization => ({
    merchantId: '', membershipId: 'member', membershipType: 'GROUP_OWNER',
    owner: true, merchantViewAllowed: false, businessViewAllowed: false,
    membershipScope: 'GROUP', storeId: null, availablePermissions: [],
    stores: [], roles: [], permissions: [], ...patch,
  });
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [{ provide: AuthService, useValue: { sessionIdentity: signal('user@test'), workspace: { invalidateRequests: () => undefined } } }],
    });
    service = TestBed.inject(StoreContextService);
  });
  it('GROUP_OWNER MERCHANT presentation, both flags, no Store -> MERCHANT', () => {
    service.applyAuthorization(snapshot({ merchantId: 'm1', membershipScope: 'MERCHANT', merchantViewAllowed: true, businessViewAllowed: true }));
    expect(service.scopeMode()).toBe('MERCHANT');
  });
  it('pure Group, valid access, no Merchant -> BUSINESS', () => {
    service.applyAuthorization(snapshot({ membershipScope: 'GROUP', businessViewAllowed: true }));
    expect(service.scopeMode()).toBe('BUSINESS');
  });
  it('valid Store selection -> STORE', () => {
    service.applyAuthorization(snapshot({ merchantId: 'm1', membershipScope: 'MERCHANT', merchantViewAllowed: true, storeId: 's1', stores: [{ storeId: 's1', storeName: 'S1' }] }));
    expect(service.scopeMode()).toBe('STORE');
  });
  it('invalid or unauthorized context -> UNRESOLVED', () => {
    service.applyAuthorization(snapshot({ membershipScope: 'GROUP', businessViewAllowed: false }));
    expect(service.scopeMode()).toBe('UNRESOLVED');
    service.applyAuthorization(snapshot({ membershipScope: 'MERCHANT', merchantViewAllowed: true }));
    expect(service.scopeMode()).toBe('UNRESOLVED');
  });
});
