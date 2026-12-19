import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { AuthzContextService } from './authz-context.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import { ScopeMode } from '../../shared/interfaces/scope-mode.interface';

describe('AuthzContextService (WC-04)', () => {
  const scopeMode = signal<ScopeMode>('UNRESOLVED');
  const workingContext = signal<any>(null);
  const currentStoreId = signal<string | null>(null);
  const ready = signal(false);
  const codes = signal<ReadonlySet<string>>(new Set(['ORDER_READ', 'MEMBER_READ']));
  let service: AuthzContextService;

  beforeEach(() => {
    scopeMode.set('UNRESOLVED');
    workingContext.set(null);
    currentStoreId.set(null);
    ready.set(false);
    TestBed.configureTestingModule({
      providers: [
        AuthzContextService,
        { provide: StoreContextService, useValue: { scopeMode, contextType: scopeMode, workingContext, currentStoreId } },
      ],
    });
    service = TestBed.inject(AuthzContextService);
    service.bind({
      ready,
      codes,
      viewIds: signal(['ORDERS']),
      viewActions: signal({ ORDERS: ['ORDER_READ'] }),
      owner: signal(false),
      groupViewAllowed: signal(true),
      merchantViewAllowed: signal(true),
    });
  });

  it('UNRESOLVED fail-closed kể cả permission rỗng', () => {
    ready.set(true);
    expect(service.can()).toBe(false);
    expect(service.can('ORDER_READ')).toBe(false);
    expect(service.denyReason({ contexts: ['STORE'] })).toBe('UNRESOLVED');
  });

  it('permission rỗng chỉ cần đúng contextType', () => {
    ready.set(true);
    scopeMode.set('GROUP');
    expect(service.can()).toBe(true);
    expect(service.can(null, 'GROUP')).toBe(true);
    expect(service.can(null, 'STORE')).toBe(false);
    expect(service.hasContext(['GROUP', 'MERCHANT'])).toBe(true);
  });

  it('can/canAll/canAny exact match, hợp mã WorkingContext', () => {
    ready.set(true);
    scopeMode.set('MERCHANT');
    workingContext.set({ permissions: ['MEMBER_MANAGE'] });
    expect(service.can('ORDER_READ')).toBe(true);
    expect(service.can('order_read')).toBe(false);
    expect(service.canAll(['ORDER_READ', 'MEMBER_MANAGE'])).toBe(true);
    expect(service.canAll(['ORDER_READ', 'NOPE'])).toBe(false);
    expect(service.canAny(['NOPE', 'MEMBER_READ'])).toBe(true);
    expect(service.canAny([])).toBe(true);
  });

  it('denyReason phân biệt WRONG_CONTEXT và MISSING_PERMISSION', () => {
    ready.set(true);
    scopeMode.set('GROUP');
    expect(service.denyReason({ contexts: ['STORE'], allOf: ['ORDER_READ'] })).toBe('WRONG_CONTEXT');
    expect(service.denyReason({ contexts: ['GROUP'], allOf: ['NOPE'] })).toBe('MISSING_PERMISSION');
    expect(service.denyReason({ contexts: ['GROUP'], allOf: ['ORDER_READ'] })).toBeNull();
  });

  it('mục còn view lọc projection cũ, mục đã migrate chỉ qua permissions', () => {
    ready.set(true);
    scopeMode.set('MERCHANT');
    expect(service.canAccess({ contexts: ['MERCHANT'], view: 'ORDERS', viewAction: 'ORDER_READ' })).toBe(true);
    expect(service.canAccess({ contexts: ['MERCHANT'], view: 'ORDERS', viewAction: 'NOPE' })).toBe(false);
    expect(service.canAccess({ contexts: ['MERCHANT'], view: 'MISSING_VIEW' })).toBe(false);
    expect(service.canAccess({ contexts: ['MERCHANT'], allOf: ['ORDER_READ'] })).toBe(true);
  });
});
