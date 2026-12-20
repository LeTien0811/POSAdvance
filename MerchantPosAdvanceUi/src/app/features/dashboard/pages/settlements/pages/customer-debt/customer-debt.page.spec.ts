import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, Subject } from 'rxjs';
import { describe, beforeEach, it, expect, vi } from 'vitest';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { CustomersService } from '../../../../../../core/services/customers/customers.service';
import { CustomerDebtService, DebtEntry, OpenObligation } from '../../../../../../core/services/finance/customer-debt.service';
import { MoneyService } from '../../../../../../core/services/finance/money.service';
import { CustomerDebtPage } from './customer-debt.page';

const customer = { customerId: 'customer-1', customerName: 'Khách QA', balance: 50_000, entryCount: 2 };
const settled = { customerId: 'customer-3', customerName: 'Khách đã tất toán', balance: 0, entryCount: 2, hasDebtHistory: true };
const legacyZero = { hasDebtHistory: false, customerId: 'customer-2', customerName: 'Khách cũ', balance: 0, entryCount: 2, legacyUnallocatedAmount: 500 };
const charge: OpenObligation = { chargeEntryId: 'debt-a', orderId: 'order-a', originalAmount: 80_000,
  allocatedAmount: 30_000, remainingAmount: 50_000, currency: 'VND', createdAt: '2026-12-20 12:08:19.392+00' };
const adjustment: DebtEntry = { id: 'return-entry-1', customerId: 'customer-1', entryType: 'RETURN_ADJUSTMENT',
  amount: 30_000, currency: 'VND', orderId: 'order-a', createdAt: '2026-12-20 12:08:19.392+00' };

describe('Sổ nợ theo Chuỗi', () => {
  const writable = signal(true);
  const merchantId = signal('merchant-1');
  let ledger: Record<string, ReturnType<typeof vi.fn>>;
  let find: ReturnType<typeof vi.fn>;
  beforeEach(() => {
    writable.set(true); merchantId.set('merchant-1');
    ledger = {
      balances: vi.fn(() => of([customer, legacyZero, settled])),
      entries: vi.fn(() => of([adjustment])),
      openObligations: vi.fn(() => of([charge])),
      legacyUnallocated: vi.fn(() => of([])),
      record: vi.fn(() => of({ entryId: 'repay-1', balance: 40_000 })),
      allocateLegacy: vi.fn(),
    };
    find = vi.fn(() => of({ exactMatches: [{ id: 'customer-2', merchantId: 'merchant-1', name: 'Khách cũ' }] }));
    TestBed.configureTestingModule({ imports: [CustomerDebtPage], providers: [
      { provide: CustomerDebtService, useValue: ledger },
      { provide: CustomersService, useValue: { lookup: find } },
      { provide: MoneyService, useValue: { listAccounts: () => of([{ id: 'cash-1', merchantId: 'merchant-1', status: 'ACTIVE', name: 'Quỹ QA' }]) } },
      { provide: AuthorizationFacade, useValue: {
        ready: signal(true), merchantId, membershipId: signal('member-1'),
        context: { contextType: signal('MERCHANT'), currentStoreId: signal(null) },
        can: (permission: string) => permission === PERMISSIONS.FINANCE.PAYMENT_DIRECTORY || writable(),
      } },
    ] });
  });
  function init() {
    const fixture = TestBed.createComponent(CustomerDebtPage);
    fixture.detectChanges();
    return fixture;
  }

  it('opts in to historical charges, defaults to all, and keeps anomalous legacy searchable', () => {
    const fixture = init();
    const page = fixture.componentInstance;
    expect(ledger['balances']).toHaveBeenCalledWith(true);
    expect(page.balances()).toEqual([customer, settled]);
    expect(fixture.nativeElement.textContent).toContain('Khách QA');
    expect(fixture.nativeElement.textContent).toContain('Khách đã tất toán');
    expect(fixture.nativeElement.textContent).not.toContain('Khách cũ');
    page.toggleLookup(); page.lookupName = 'Khách cũ'; page.lookupPhone = '0900000000'; page.lookup();
    page.pick(page.candidates()[0]);
    expect(ledger['entries']).toHaveBeenCalledWith('customer-2');
  });

  it('sorts the entire returned dataset numerically before paging and never treats a legacy anomaly as paid', () => {
    const small = { ...customer, customerId: 'small', balance: 900 };
    const big = { ...customer, customerId: 'big', balance: 1_000 };
    const history = { ...legacyZero, hasDebtHistory: true };
    ledger['balances'].mockReturnValue(of([small, big, settled, history]));
    const page = init().componentInstance;
    expect(page.balances().slice(0, 2).map(row => row.customerId)).toEqual(['big', 'small']);
    page.first.set(15);
    page.setSort('ASC');
    expect(page.first()).toBe(0);
    expect(page.balances().slice(-2).map(row => row.customerId)).toEqual(['small', 'big']);
    page.setFilter('OPEN');
    expect(page.balances()).toEqual([small, big]);
    page.setFilter('SETTLED');
    expect(page.balances()).toEqual([settled]);
    expect(page.balanceLabel(history)).toBe('Cần đối soát');
  });

  it('settled customers open history only and cannot invoke payment handler', () => {
    const page = init().componentInstance;
    page.select(settled, true);
    expect(page.selected()).toBeNull();
    page.select(settled);
    expect(page.selected()?.id).toBe(settled.customerId);
    expect(ledger['entries']).toHaveBeenCalledWith(settled.customerId);
    expect(page.canRecordSelected()).toBe(false);
    page.moneyAccountId = 'cash-1'; page.changeAmount(50);
    page.record();
    expect(ledger['record']).not.toHaveBeenCalled();
  });

  it('shows a source-backed adjustment distinctly from a repayment', () => {
    const fixture = init();
    const page = fixture.componentInstance;
    page.select(customer);
    expect(page.entries()).toEqual([adjustment]);
    expect(page.typeLabel(adjustment.entryType)).toBe('Giảm nợ do trả hàng');
    expect(page.typeLabel('REPAYMENT')).toBe('Thu nợ');
    expect(page.formatTime(adjustment.createdAt)).toMatch(/19:08/);
    expect(page.formatMoney(30_000, 'VND')).toBe('30.000 ₫');
  });

  it('selects and prefills only one available obligation and submits exact proof', () => {
    const page = init().componentInstance;
    page.select(customer, true);
    page.changeAmount(10_000);
    page.record();
    expect(ledger['record']).not.toHaveBeenCalled(); // no silently selected cash account
    page.moneyAccountId = 'cash-1';
    page.record();
    expect(ledger['record']).toHaveBeenCalledWith(expect.objectContaining({
      customerId: 'customer-1', entryType: 'REPAYMENT', amount: 10_000, moneyAccountId: 'cash-1',
      idempotencyKey: expect.any(String), allocations: [{ chargeEntryId: 'debt-a', amount: 10_000 }],
    }));
  });

  it('checks positive amount, real balance, per-slip cap and manual sum with several obligations', () => {
    const small = { ...charge, chargeEntryId: 'debt-b', remainingAmount: 10_000 };
    ledger['openObligations'].mockReturnValue(of([charge, small]));
    const page = init().componentInstance;
    page.select(customer, true); page.moneyAccountId = 'cash-1';
    page.changeAmount(0); page.record();
    page.changeAmount(60_000); page.record();
    page.changeAmount(20_000); page.record();
    expect(page.allocations()).toEqual([]); // no FIFO or automatic distribution
    page.allocateFull(small); page.record();
    page.allocationAmounts = { 'debt-a': 7_000, 'debt-b': 13_000 }; page.record();
    page.allocationAmounts = { 'debt-a': 7_000, 'debt-b': 8_000 }; page.record();
    expect(ledger['record']).not.toHaveBeenCalled();
    page.allocateFull(charge); page.record();
    expect(ledger['record']).toHaveBeenCalledWith(expect.objectContaining({
      amount: 20_000, allocations: [{ chargeEntryId: 'debt-a', amount: 20_000 }],
    }));
  });

  it('blocks existing legacy allocation problem and denies direct write without permission', () => {
    ledger['legacyUnallocated'].mockReturnValue(of([{ entryId: 'old-payment', unallocatedAmount: 7 }]));
    const page = init().componentInstance;
    page.select(customer);
    page.moneyAccountId = 'cash-1'; page.changeAmount(20_000); page.record();
    expect(page.error()).toContain('Đối soát');
    writable.set(false);
    page.entryType = 'CHARGE'; page.record();
    expect(ledger['record']).not.toHaveBeenCalled();
  });

  it('rejects response from prior Merchant before rendering or recording', () => {
    const pending = new Subject<DebtEntry[]>();
    ledger['entries'].mockReturnValue(pending);
    const fixture = init();
    const page = fixture.componentInstance;
    page.select(customer);
    merchantId.set('merchant-2');
    pending.next([adjustment]); pending.complete();
    page.moneyAccountId = 'cash-1'; page.changeAmount(2_000); page.record();
    expect(page.entries()).toEqual([]);
    expect(ledger['record']).not.toHaveBeenCalled();
  });
});
