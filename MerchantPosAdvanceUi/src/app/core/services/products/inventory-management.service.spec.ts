import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { InventoryManagementService } from './inventory-management.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';

describe('InventoryManagementService - Reconciliation & Audit Endpoints (Backend SSOT)', () => {
  let service: InventoryManagementService;
  let mockApiService: any;
  let mockLogger: any;

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
      put: vi.fn(),
      delete: vi.fn(),
    };

    mockLogger = {
      debug: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        InventoryManagementService,
        { provide: ApiService, useValue: mockApiService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(InventoryManagementService);
  });

  it('getReconciliation gọi đúng endpoint GET /api/v1/inventory/reconciliation', () => {
    mockApiService.get.mockReturnValue(of({ status: 'SUCCESS', data: { content: [], totalElements: 0 } }));

    service.getReconciliation({ storeId: 'store-uuid-1', page: 0, size: 20 }).subscribe((res) => {
      expect(res.status).toBe('SUCCESS');
    });

    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/inventory/reconciliation', {
      storeId: 'store-uuid-1',
      page: 0,
      size: 20,
    });
  });

  it('getLotReconciliation gọi đúng endpoint GET /api/v1/inventory/lots/reconciliation', () => {
    mockApiService.get.mockReturnValue(
      of({
        status: 'SUCCESS',
        data: { storeId: 'store-uuid-1', allMatched: true, totalCheckedProducts: 1, items: [] },
      }),
    );

    service.getLotReconciliation('store-uuid-1').subscribe((res) => {
      expect(res.data.allMatched).toBe(true);
    });

    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/inventory/lots/reconciliation', {
      storeId: 'store-uuid-1',
    });
  });

  it('getExpiryReport gọi đúng endpoint GET /api/v1/inventory/lots/expiry-report với số ngày mặc định hoặc chỉ định', () => {
    mockApiService.get.mockReturnValue(of({ status: 'SUCCESS', data: [] }));

    service.getExpiryReport('store-uuid-1', 45).subscribe();

    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/inventory/lots/expiry-report', {
      storeId: 'store-uuid-1',
      days: 45,
    });

    service.getExpiryReport('store-uuid-1').subscribe();

    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/inventory/lots/expiry-report', {
      storeId: 'store-uuid-1',
      days: 30,
    });
  });
});
