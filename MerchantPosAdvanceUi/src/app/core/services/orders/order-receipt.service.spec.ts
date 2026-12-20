import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { OrderReceiptService, decodeManagerReceiptResponse } from './order-receipt.service';
import { ApiService } from '../systems/api.service';
import { TEST_RECEIPT } from '../../../shared/interfaces/order-receipt.fixture';

describe('Receipt HTTP snapshot contract', () => {
  it('loads the actual receipt endpoint without price lookups', () => {
    const get = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let result: unknown;
    TestBed.inject(OrderReceiptService).get('order').subscribe((r) => (result = r));
    expect(result).toEqual(TEST_RECEIPT);
    expect(get).toHaveBeenCalledWith('/api/v1/orders/order/receipt');
  });

  it('loads the own-receipt endpoint for cashier own order', () => {
    const get = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let result: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe((r) => (result = r));
    expect(result).toEqual(TEST_RECEIPT);
    expect(get).toHaveBeenCalledWith('/api/v1/orders/order/own-receipt');
  });

  it('rejects missing money instead of substituting zero in receipt endpoint', () => {
    TestBed.configureTestingModule({
      providers: [
        {
          provide: ApiService,
          useValue: { get: () => of({ ...TEST_RECEIPT, totalAmount: null }) },
        },
      ],
    });
    let error: unknown;
    TestBed.inject(OrderReceiptService).get('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
  });

  it('rejects corrupt snapshot in own-receipt endpoint', () => {
    TestBed.configureTestingModule({
      providers: [
        {
          provide: ApiService,
          useValue: { get: () => of({ ...TEST_RECEIPT, items: [{ ...TEST_RECEIPT.items[0], unitPrice: 'invalid' }] }) },
        },
      ],
    });
    let error: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
  });

  it('rejects wrapped response to detect contract drift in own-receipt', () => {
    const get = vi.fn().mockReturnValue(of({ data: TEST_RECEIPT }));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let error: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
    expect((error as Error).message).toContain('CONTRACT_DRIFT_DETECTED');
  });

  it('rejects non-PAID status in own-receipt decoder', () => {
    const get = vi.fn().mockReturnValue(of({ ...TEST_RECEIPT, status: 'AWAITING_PAYMENT' }));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let error: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
    expect((error as Error).message).toContain('INVALID_RECEIPT_SNAPSHOT');
  });

  it('rejects non-CASH paymentMethod in own-receipt decoder', () => {
    const get = vi.fn().mockReturnValue(of({ ...TEST_RECEIPT, paymentMethod: 'CREDIT_CARD' }));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let error: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
    expect((error as Error).message).toContain('INVALID_RECEIPT_SNAPSHOT');
  });

  it('rejects number totalAmount instead of string decimal in own-receipt', () => {
    const get = vi.fn().mockReturnValue(of({ ...TEST_RECEIPT, totalAmount: 16000 }));
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: { get } }] });
    let error: unknown;
    TestBed.inject(OrderReceiptService).getOwnReceipt('order').subscribe({ error: (e) => (error = e) });
    expect(error).toBeInstanceOf(Error);
    expect((error as Error).message).toContain('INVALID_RECEIPT_SNAPSHOT');
  });
});

describe('Canonical stored POS receipt allocations', () => {
  const raw = { ...TEST_RECEIPT, totalAmount: '110000.0000', status: 'COMPLETED', currencyCode: 'VND',
    payments: [{ method: 'CASH', amount: '60000.0000', reference: 'NEVER-IN-PRINT' },
      { method: 'DEBT', amount: '50000.0000' }] };

  it('preserves exact decimal amounts, omits provider reference and accepts canonical mixed receipt', () => {
    const receipt = decodeManagerReceiptResponse(raw, raw.orderId);
    expect(receipt.payments).toEqual([{ method: 'CASH', amount: '60000.0000' }, { method: 'DEBT', amount: '50000.0000' }]);
    expect(JSON.stringify(receipt.payments)).not.toContain('NEVER-IN-PRINT');
  });

  it('rejects inconsistent sums, duplicated/unknown legs and JS money numbers', () => {
    for (const payments of [
      [{ method: 'CASH', amount: '60000' }],
      [{ method: 'CASH', amount: 110000 }],
      [{ method: 'CASH', amount: '60000' }, { method: 'CASH', amount: '50000' }],
      [{ method: 'UNVERIFIED', amount: '110000' }],
      [{ method: 'DEBT', amount: '-110000' }],
    ]) expect(() => decodeManagerReceiptResponse({ ...raw, payments }, raw.orderId)).toThrow('INVALID_RECEIPT');
  });

  it('preserves legacy absence, and an explicitly empty paid-zero allocation without guessing any payment', () => {
    expect(decodeManagerReceiptResponse(TEST_RECEIPT, TEST_RECEIPT.orderId).payments).toBeUndefined();
    expect(decodeManagerReceiptResponse({ ...raw, totalAmount: '0.0000', payments: [] }, raw.orderId).payments).toEqual([]);
  });
});
