import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { StoreContextService } from './store-context.service';
import { AuthService } from './auth.service';
import { WorkspaceAuthorization } from '../../authorization/authorization.model';

describe('Authoritative Store context', () => {
  let service: StoreContextService;
  const snapshot = (owner = false): WorkspaceAuthorization => ({
    subjectId: 'user', merchantId: 'merchant', membershipId: 'member', membershipType: owner ? 'MERCHANT_OWNER' : 'MERCHANT_STAFF',
    membershipScope: 'MERCHANT', membershipDomain: 'MERCHANT', owner, merchantViewAllowed: owner,
    businessViewAllowed: false, storeId: null, permissions: [], roles: [], availablePermissions: [],
    stores: [{ storeId: 'a', storeName: 'Store A' }, { storeId: 'b', storeName: 'Store B' }],
  });
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: { sessionIdentity: signal('user@test'), workspace: { selectStore: vi.fn(), syncResolvedStore: vi.fn(), invalidateRequests: vi.fn() } } }] });
    service = TestBed.inject(StoreContextService);
  });
  it('starts closed without fake stores or role inference', () => {
    expect(service.stores()).toEqual([]);
    expect(service.currentStoreId()).toBeNull();
    expect(service.selectMerchantScope()).toBe(false);
  });
  it('does not silently pick the first assigned Store', () => {
    service.applyAuthorization(snapshot());
    expect(service.stores()).toHaveLength(2);
    expect(service.currentStoreId()).toBeNull();
  });
  it('lets Staff choose each assigned Store but refuses unassigned Store', () => {
    service.applyAuthorization(snapshot());
    expect(service.setCurrentStore('a')).toBe(true);
    expect(service.setCurrentStore('b')).toBe(true);
    expect(service.currentStoreId()).toBe('b');
    expect(service.setCurrentStore('c')).toBe(false);
    expect(service.currentStoreId()).toBe('b');
    expect(service.selectMerchantScope()).toBe(false);
  });
  it('allows Merchant view only when the backend explicitly permits it', () => {
    service.applyAuthorization(snapshot(true));
    expect(service.isMerchantScope()).toBe(true);
    service.setCurrentStore('a');
    expect(service.selectMerchantScope()).toBe(true);
    expect(service.currentStoreId()).toBeNull();
  });
  it('removes a revoked Store and clears previous tenant metadata', () => {
    const context = snapshot(); context.storeId = 'a';
    service.applyAuthorization(context);
    expect(service.currentStoreId()).toBe('a');
    service.applyAuthorization({ ...context, stores: [] });
    expect(service.currentStoreId()).toBeNull();
    service.reset();
    expect(service.merchantId()).toBeNull();
    expect(service.stores()).toEqual([]);
  });
});
