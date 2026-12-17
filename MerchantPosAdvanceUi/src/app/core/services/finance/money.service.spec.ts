import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { MoneyOutcome, MoneyService, PosCashAccount } from './money.service';

describe('MoneyService reconciliation and POS account contracts', () => {
  const get = vi.fn();
  let service: MoneyService;

  beforeEach(() => {
    get.mockReset();
    TestBed.configureTestingModule({
      providers: [{ provide: ApiService, useValue: { get } }],
    });
    service = TestBed.inject(MoneyService);
  });

  it.each(['COMMITTED', 'NOT_FOUND_UNKNOWN'] as const)(
    'preserves %s outcome without a mutation or status reinterpretation',
    (status) => {
      const response: MoneyOutcome = { status };
      const key = 'transfer / retry?x=1&y=2';
      get.mockReturnValue(of(response));
      let result: MoneyOutcome | undefined;
      service.outcome(key).subscribe(value => result = value);
      expect(get).toHaveBeenCalledExactlyOnceWith(
        '/api/v1/finance/money/outcome?idempotencyKey=' + encodeURIComponent(key),
      );
      expect(result).toEqual(response);
    },
  );

  it('keeps the dedicated minimal POS cash account lookup', () => {
    const response: PosCashAccount[] = [
      { id: 'cash-1', name: 'Cash', storeId: 'store-1', accountType: 'CASH', status: 'ACTIVE' },
    ];
    get.mockReturnValue(of(response));
    let result: PosCashAccount[] | undefined;
    service.listPosCashAccounts().subscribe(value => result = value);
    expect(get).toHaveBeenCalledExactlyOnceWith('/api/v1/finance/money/pos-cash-accounts');
    expect(result).toEqual(response);
  });
});
