import { TestBed } from '@angular/core/testing';
import { HttpHeaders } from '@angular/common/http';
import { of } from 'rxjs';
import { vi } from 'vitest';
import {
  allowsBusinessView,
  formatInStoreZone,
  OperationalShiftService,
  OperationalStatus,
  SHIFT_BROADCAST_CHANNEL,
  toStoreDeadlineIso,
} from './operational-shift.service';
import { ApiService } from '../systems/api.service';
import { BusinessStateResetService } from '../../authorization/business-state-reset.service';
import { OrderService } from '../orders/order.service';
import { PosService } from '../orders/pos.service';
import { ProductManagementQueryService } from '../products/product-management-query.service';
import { ProductService } from '../products/products.service';
import { LedgerService } from './ledger.service';
import { AiAssistantService } from '../ai/ai-assistant.service';

describe('Operational Shift workspace', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  it('renders staff business content only for a current OPEN status when a shift is required', () => {
    const open: OperationalStatus = { required: true, exempt: false, status: 'OPEN' };
    expect(allowsBusinessView('store-a', { key: 'store-a', status: open })).toBe(true);
    expect(allowsBusinessView('store-b', { key: 'store-a', status: open })).toBe(false);
    expect(allowsBusinessView('store-a', { key: 'store-a', status: null })).toBe(false);
    for (const status of ['NO_ACTIVE_SHIFT', 'EXPIRED', 'CLOSING', 'CLOSED'] as const) {
      expect(allowsBusinessView('store-a', { key: 'store-a', status: { ...open, status, effectiveStatus: status } })).toBe(false);
    }
    expect(
      allowsBusinessView('store-a', {
        key: 'store-a',
        status: { ...open, status: 'OPEN', effectiveStatus: 'EXPIRED' },
      }),
    ).toBe(false);
  });

  it('accepts an explicit exemption or an environment with enforcement disabled', () => {
    const status: OperationalStatus = { required: true, exempt: true, status: 'NO_ACTIVE_SHIFT' };
    expect(allowsBusinessView('staff', { key: 'staff', status })).toBe(true);
    expect(allowsBusinessView('staff', { key: 'staff', status: { ...status, exempt: false, required: false } })).toBe(true);
  });

  it('clears in-memory business caches and closed-shift storage without removing theme or unrelated keys', () => {
    const orders = { clear: vi.fn() };
    const pos = { clearTransientState: vi.fn(), clearClosedStorage: vi.fn() };
    const productQueries = { clear: vi.fn() };
    const products = { clear: vi.fn() };
    const ledger = { clear: vi.fn() };
    const ai = { clear: vi.fn() };

    TestBed.configureTestingModule({
      providers: [
        BusinessStateResetService,
        { provide: OrderService, useValue: orders },
        { provide: PosService, useValue: pos },
        { provide: ProductManagementQueryService, useValue: productQueries },
        { provide: ProductService, useValue: products },
        { provide: LedgerService, useValue: ledger },
        { provide: AiAssistantService, useValue: ai },
      ],
    });

    const reset = TestBed.inject(BusinessStateResetService);
    reset.clearInMemory();
    expect(orders.clear).toHaveBeenCalledOnce();
    expect(pos.clearTransientState).toHaveBeenCalledOnce();
    expect(productQueries.clear).toHaveBeenCalledOnce();
    expect(products.clear).toHaveBeenCalledOnce();
    expect(ledger.clear).toHaveBeenCalledOnce();
    expect(ai.clear).toHaveBeenCalledOnce();

    sessionStorage.setItem('pos_parked_orders_m1_STORE_mem1_s1_sub1', '[{"id":"1"}]');
    sessionStorage.setItem('pos_parked_orders_m2_STORE_mem2_s2_sub2', '[{"id":"2"}]');
    sessionStorage.setItem('finpos-theme', 'dark');
    sessionStorage.setItem('posadvance_other_pref', 'keep');

    reset.clearClosedShiftStorage({
      merchantId: 'm1',
      domain: 'STORE',
      membershipId: 'mem1',
      storeId: 's1',
      subjectId: 'sub1',
    });

    expect(pos.clearClosedStorage).toHaveBeenCalledOnce();
    expect(sessionStorage.getItem('pos_parked_orders_m1_STORE_mem1_s1_sub1')).toBeNull();
    expect(sessionStorage.getItem('pos_parked_orders_m2_STORE_mem2_s2_sub2')).toBe('[{"id":"2"}]');
    expect(sessionStorage.getItem('finpos-theme')).toBe('dark');
    expect(sessionStorage.getItem('posadvance_other_pref')).toBe('keep');
  });

  it('loads read-only own membership/work-terms and broadcasts shift state updates across tabs', () => {
    const api = { get: vi.fn().mockReturnValue(of({})) };
    TestBed.configureTestingModule({
      providers: [
        OperationalShiftService,
        { provide: ApiService, useValue: api },
      ],
    });
    const service = TestBed.inject(OperationalShiftService);
    service.ownMembership().subscribe();
    service.ownWorkTerms().subscribe();

    expect(api.get).toHaveBeenCalledWith('/api/v1/memberships/me');
    expect(api.get).toHaveBeenCalledWith('/api/v1/memberships/me/work-history/stores', {
      page: 0,
      size: 5,
    });

    const posted: Array<{ channel: string; payload: unknown }> = [];
    const orig = (globalThis as { BroadcastChannel?: unknown }).BroadcastChannel;
    (globalThis as { BroadcastChannel: unknown }).BroadcastChannel = class {
      constructor(private readonly name: string) {}
      postMessage(payload: unknown) {
        posted.push({ channel: this.name, payload });
      }
      close() {}
    };
    try {
      service.notifyShiftChanged('store-1');
    } finally {
      (globalThis as { BroadcastChannel?: unknown }).BroadcastChannel = orig;
    }
    expect(posted).toHaveLength(1);
    expect(posted[0].channel).toBe(SHIFT_BROADCAST_CHANNEL);
    expect((posted[0].payload as { storeId: string }).storeId).toBe('store-1');
  });

  it('converts store-timezone open/extend deadlines cleanly and sends extend/open/audit API contracts', () => {
    expect(toStoreDeadlineIso('2026-12-16', '02:30', 'Asia/Ho_Chi_Minh')).toBe('2026-12-16T02:30:00+07:00');
    expect(toStoreDeadlineIso('2026-12-15', '18:00', 'UTC')).toBe('2026-12-15T18:00:00+00:00');
    expect(formatInStoreZone('2026-12-15T17:00:00Z', 'Asia/Ho_Chi_Minh')).toContain('16/12/2026');

    const api = { get: vi.fn().mockReturnValue(of([])), post: vi.fn().mockReturnValue(of({})) };
    TestBed.configureTestingModule({
      providers: [
        OperationalShiftService,
        { provide: ApiService, useValue: api },
      ],
    });
    const service = TestBed.inject(OperationalShiftService);

    service.list('store-1', 0, true).subscribe();
    expect(api.get).toHaveBeenCalledWith('/api/v1/operational-shifts', {
      storeId: 'store-1',
      page: 0,
      backlogOnly: true,
    });

    service
      .open(
        'store-1',
        { membershipId: 'mem-1', membershipDomain: 'STORE', workingId: 'wrk-1' },
        '2026-12-16T02:30:00+07:00',
        'open-key-1',
      )
      .subscribe();
    expect(api.post).toHaveBeenCalledWith(
      '/api/v1/operational-shifts',
      {
        storeId: 'store-1',
        membershipId: 'mem-1',
        membershipDomain: 'STORE',
        authorizedUntil: '2026-12-16T02:30:00+07:00',
      },
      expect.any(HttpHeaders),
    );

    service
      .extend(
        {
          id: 'shift-1',
          storeId: 'store-1',
          membershipId: 'mem-1',
          membershipDomain: 'STORE',
          subjectId: 'sub-1',
          status: 'OPEN',
          openedBy: 'mgr-1',
          openedAt: '2026-12-15T01:00:00Z',
          authorizedUntil: '2026-12-15T09:00:00Z',
          version: 2,
        },
        '2026-12-15T11:00:00Z',
        'Khách cuối giờ đông',
        'ext-key-1',
      )
      .subscribe();
    expect(api.post).toHaveBeenCalledWith(
      '/api/v1/operational-shifts/shift-1/extend',
      {
        storeId: 'store-1',
        version: 2,
        authorizedUntil: '2026-12-15T11:00:00Z',
        reason: 'Khách cuối giờ đông',
      },
      expect.any(HttpHeaders),
    );

    service.extensions('store-1', 'shift-1').subscribe();
    expect(api.get).toHaveBeenCalledWith('/api/v1/operational-shifts/shift-1/extensions', {
      storeId: 'store-1',
    });
  });
});
