import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { OrderService } from './order.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { OwnOrderPaymentStatusResponse } from '../../../shared/interfaces/order.interface';

describe('OrderService', () => {
  let service: OrderService;
  let mockApi: {
    get: ReturnType<typeof vi.fn>;
    post: ReturnType<typeof vi.fn>;
  };
  let mockLogger: {
    error: ReturnType<typeof vi.fn>;
    info: ReturnType<typeof vi.fn>;
  };

  const mockOwnStatus: OwnOrderPaymentStatusResponse = {
    orderId: 'ord-123',
    storeId: 'store-1',
    cashierKeycloakUserId: 'cashier-001',
    orderStatus: 'PAID',
    paymentMethod: 'CASH',
    totalAmount: '50000',
    currencyCode: 'VND',
    evidenceSource: 'PERSISTED_ORDER',
    observedAt: '2026-11-18T10:00:00Z',
  };

  beforeEach(() => {
    mockApi = {
      get: vi.fn(),
      post: vi.fn(),
    };
    mockLogger = {
      error: vi.fn(),
      info: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        OrderService,
        { provide: ApiService, useValue: mockApi },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(OrderService);
  });

  it('gọi đúng endpoint getOwnPaymentStatus không qua data wrapper', () => {
    mockApi.get.mockReturnValue(of(mockOwnStatus));
    let result: OwnOrderPaymentStatusResponse | undefined;

    service.getOwnPaymentStatus('ord-123').subscribe((res) => {
      result = res;
    });

    expect(mockApi.get).toHaveBeenCalledWith('/api/v1/orders/ord-123/own-payment-status');
    expect(result).toEqual(mockOwnStatus);
    expect(result?.orderStatus).toBe('PAID');
    expect(result?.evidenceSource).toBe('PERSISTED_ORDER');
  });

  it('xử lý lỗi 403 Forbidden khi getOwnPaymentStatus bị từ chối quyền', () => {
    mockApi.get.mockReturnValue(throwError(() => ({ status: 403, error: { message: 'OWN_ORDER_READ_ACCESS_DENIED' } })));
    let capturedError: any;

    service.getOwnPaymentStatus('ord-123').subscribe({
      error: (err) => {
        capturedError = err;
      },
    });

    expect(capturedError?.status).toBe(403);
    expect(capturedError?.error?.message).toBe('OWN_ORDER_READ_ACCESS_DENIED');
  });

  it('gọi getOrder thành công với tham số encode URI', () => {
    mockApi.get.mockReturnValue(of({ id: 'ord/123', orderCode: 'ORD-123', status: 'PAID' }));
    let result: any;

    service.getOrder('ord/123').subscribe((res) => {
      result = res;
    });

    expect(mockApi.get).toHaveBeenCalledWith('/api/v1/orders/ord%2F123');
    expect(result?.id).toBe('ord/123');
  });

  it('từ chối phản hồi bị bọc data để phát hiện Contract Drift', () => {
    mockApi.get.mockReturnValue(of({ data: mockOwnStatus }));
    let error: any;

    service.getOwnPaymentStatus('ord-123').subscribe({
      error: (err) => (error = err),
    });

    expect(error).toBeInstanceOf(Error);
    expect(error.message).toContain('CONTRACT_DRIFT_DETECTED');
  });

  it('từ chối khi totalAmount không phải chuỗi số thập phân hợp lệ', () => {
    mockApi.get.mockReturnValue(of({ ...mockOwnStatus, totalAmount: 50000 }));
    let error: any;

    service.getOwnPaymentStatus('ord-123').subscribe({
      error: (err) => (error = err),
    });

    expect(error).toBeInstanceOf(Error);
    expect(error.message).toContain('INVALID_OWN_PAYMENT_STATUS_RESPONSE');
  });

  it('chấp nhận currencyCode là null mà không tự gán VND', () => {
    mockApi.get.mockReturnValue(of({ ...mockOwnStatus, currencyCode: null }));
    let result: OwnOrderPaymentStatusResponse | undefined;

    service.getOwnPaymentStatus('ord-123').subscribe((res) => {
      result = res;
    });

    expect(result?.currencyCode).toBeNull();
  });
});
