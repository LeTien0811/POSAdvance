import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { BankPosService } from './bank-pos.service';
import { FinanceManagementService } from './finance-management.service';
import { ApiService } from '../systems/api.service';
import { StoreContextService } from '../merchants/store-context.service';
describe('Bank account Store scope', () => {
  const selected = signal<string | null>('a');
  let finance: {getBankAccounts: ReturnType<typeof vi.fn>};
  let api: {post: ReturnType<typeof vi.fn>};
  let service: BankPosService;
  beforeEach(() => {
    selected.set('a'); finance = {getBankAccounts: vi.fn()}; api = {post: vi.fn()};
    TestBed.configureTestingModule({providers: [{provide: ApiService, useValue: api}, {provide: FinanceManagementService, useValue: finance}, {provide: StoreContextService, useValue: {currentStoreId: selected}}]});
    service = TestBed.inject(BankPosService);
  });
  it('does not substitute another Store bank account', () => {
    finance.getBankAccounts.mockReturnValue(of([{storeId: 'b', bankCode: 'OTHER', bankAccountNumberMasked: '****1234', payosStatus: 'VERIFIED'}]));
    service.getBankAccount().subscribe(account => {expect(account.bankCode).toBe(''); expect(account.payosStatus).toBe('UNLINKED');});
  });
  it('propagates API denial instead of presenting a fake unlinked account', () => {
    finance.getBankAccounts.mockReturnValue(throwError(() => new Error('Forbidden')));
    const error = vi.fn(); const next = vi.fn(); service.getBankAccount().subscribe({next, error});
    expect(next).not.toHaveBeenCalled(); expect(error).toHaveBeenCalled();
  });
  it('sends the selected Store and uses the masked backend write response', () => {
    api.post.mockReturnValue(of({bankCode: 'BANK', bankAccountNumberMasked: '****1234', payosStatus: 'PENDING_VERIFICATION'}));
    service.addBankAccount({bankCode: 'BANK', bankAccountNumber: '12341234'}).subscribe(result => expect(result.bankAccountNumber).toBe('****1234'));
    expect(api.post).toHaveBeenCalledWith('/api/v1/finances/banks', {bankCode: 'BANK', bankAccountNumber: '12341234', storeId: 'a'});
  });
});
