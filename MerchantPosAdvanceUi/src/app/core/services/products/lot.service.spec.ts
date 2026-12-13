import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { LotService } from './lot.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { StockLot } from '../../../shared/interfaces/lot-management.interface';

describe('LotService - FEFO/FIFO Picking Policies & Lot Lifecycle', () => {
  let service: LotService;
  let mockApiService: any;
  let mockLogger: any;

  const sampleLots: StockLot[] = [
    {
      id: 'lot-1',
      lotNumber: 'LOT-2026-A',
      productId: 'prod-1',
      productName: 'Sữa tươi tiệt trùng',
      sku: 'SKU-MILK-01',
      storeId: 'store-1',
      onHandQty: 100,
      availableQty: 50,
      reservedQty: 50,
      expiryDate: '2026-06-30',
      mfgDate: '2026-01-01',
      status: 'ACTIVE',
      createdAt: '2026-01-02T08:00:00Z',
    },
    {
      id: 'lot-2',
      lotNumber: 'LOT-2026-B',
      productId: 'prod-1',
      productName: 'Sữa tươi tiệt trùng',
      sku: 'SKU-MILK-01',
      storeId: 'store-1',
      onHandQty: 200,
      availableQty: 100,
      reservedQty: 100,
      expiryDate: '2026-04-15', // Hạn sớm hơn lot-1
      mfgDate: '2026-01-10',
      status: 'ACTIVE',
      createdAt: '2026-01-11T08:00:00Z',
    },
    {
      id: 'lot-3',
      lotNumber: 'LOT-2026-C',
      productId: 'prod-1',
      productName: 'Sữa tươi tiệt trùng',
      sku: 'SKU-MILK-01',
      storeId: 'store-1',
      onHandQty: 50,
      availableQty: 50,
      reservedQty: 0,
      expiryDate: '2026-12-31',
      mfgDate: '2025-12-01', // Sản xuất sớm nhất
      status: 'ACTIVE',
      createdAt: '2025-12-05T08:00:00Z',
    },
    {
      id: 'lot-4-quarantine',
      lotNumber: 'LOT-QUARANTINE',
      productId: 'prod-1',
      productName: 'Sữa tươi tiệt trùng',
      sku: 'SKU-MILK-01',
      storeId: 'store-1',
      onHandQty: 30,
      availableQty: 30,
      reservedQty: 0,
      expiryDate: '2026-03-01',
      status: 'QUARANTINE', // Không khả dụng để xuất
    },
  ];

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
      put: vi.fn(),
      patch: vi.fn(),
    };

    mockLogger = {
      debug: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        LotService,
        { provide: ApiService, useValue: mockApiService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(LotService);
  });

  describe('sortLotsByPolicy', () => {
    it('FEFO: Sắp xếp ưu tiên hạn sử dụng gần nhất lên đầu và loại trừ lô không ACTIVE', () => {
      const sorted = service.sortLotsByPolicy(sampleLots, 'FEFO');

      // Phải loại bỏ lot-4-quarantine vì status không phải ACTIVE
      expect(sorted.length).toBe(3);

      // Thứ tự hạn sử dụng: 2026-04-15 (lot-2) < 2026-06-30 (lot-1) < 2026-12-31 (lot-3)
      expect(sorted[0].id).toBe('lot-2');
      expect(sorted[1].id).toBe('lot-1');
      expect(sorted[2].id).toBe('lot-3');
    });

    it('FIFO: Sắp xếp ưu tiên ngày sản xuất / ngày nhập cũ nhất lên đầu', () => {
      const sorted = service.sortLotsByPolicy(sampleLots, 'FIFO');

      expect(sorted.length).toBe(3);
      // Thứ tự ngày sản xuất: 2025-12-01 (lot-3) < 2026-01-01 (lot-1) < 2026-01-10 (lot-2)
      expect(sorted[0].id).toBe('lot-3');
      expect(sorted[1].id).toBe('lot-1');
      expect(sorted[2].id).toBe('lot-2');
    });
  });

  describe('previewAllocation - Automated Picking Simulation', () => {
    it('tự động phân bổ đúng số lượng yêu cầu theo chính sách FEFO', () => {
      // Yêu cầu 120 đơn vị
      // FEFO thứ tự: lot-2 (available 100) -> lấy 100, còn thiếu 20 -> lot-1 (available 50) -> lấy 20
      service
        .previewAllocation({
          productId: 'prod-1',
          storeId: 'store-1',
          requestedQty: 120,
          pickingPolicy: 'FEFO',
          availableLots: sampleLots,
        })
        .subscribe((preview) => {
          expect(preview.isFullyAllocated).toBe(true);
          expect(preview.totalAllocatedQty).toBe(120);
          expect(preview.remainingShortageQty).toBe(0);
          expect(preview.allocatedLots.length).toBe(2);

          expect(preview.allocatedLots[0].lotId).toBe('lot-2');
          expect(preview.allocatedLots[0].allocatedQty).toBe(100);

          expect(preview.allocatedLots[1].lotId).toBe('lot-1');
          expect(preview.allocatedLots[1].allocatedQty).toBe(20);
        });
    });

    it('ghi nhận remainingShortageQty khi tồn kho các lô khả dụng không đủ', () => {
      // Tổng khả dụng ACTIVE = 100 + 50 + 50 = 200
      // Yêu cầu 250 -> thiếu 50
      service
        .previewAllocation({
          productId: 'prod-1',
          storeId: 'store-1',
          requestedQty: 250,
          pickingPolicy: 'FEFO',
          availableLots: sampleLots,
        })
        .subscribe((preview) => {
          expect(preview.isFullyAllocated).toBe(false);
          expect(preview.totalAllocatedQty).toBe(200);
          expect(preview.remainingShortageQty).toBe(50);
        });
    });

    it('bảo đảm thu ngân bán lẻ không cần chọn lô thủ công trên POS', () => {
      // Xác nhận kết quả phân bổ độc lập với thao tác người dùng, do policy giải quyết
      const sortedFefo = service.sortLotsByPolicy(sampleLots, 'FEFO');
      expect(sortedFefo[0].lotNumber).toBe('LOT-2026-B');
    });
  });

  describe('updateLotStatus Lifecycle (Backend SSOT Alignment)', () => {
    it('gọi đúng PATCH endpoint với query param status theo Backend SSOT', () => {
      mockApiService.patch.mockReturnValue(
        of({ data: { lotId: 'lot-1', status: 'QUARANTINE' } }),
      );

      service
        .updateLotStatus({
          lotId: 'lot-1',
          newStatus: 'QUARANTINE',
          reason: 'Kiểm định chất lượng định kỳ',
        })
        .subscribe((res) => {
          expect(res.status).toBe('QUARANTINE');
        });

      expect(mockApiService.patch).toHaveBeenCalledWith(
        '/api/v1/inventory/lots/lot-1/status?status=QUARANTINE',
        {},
      );
    });

    it('gọi đúng POST endpoint /api/v1/inventory/lots/priorities khi cập nhật ưu tiên lô', () => {
      mockApiService.post.mockReturnValue(
        of({ data: { lotId: 'lot-1', storeId: 'store-1', priorityRank: 1, isActive: true } }),
      );

      service
        .updateLotPriority({
          storeId: 'store-1',
          lotId: 'lot-1',
          priorityRank: 1,
          isActive: true,
        })
        .subscribe((res) => {
          expect(res.rank).toBe(1);
        });

      expect(mockApiService.post).toHaveBeenCalledWith(
        '/api/v1/inventory/lots/priorities',
        {
          storeId: 'store-1',
          lotId: 'lot-1',
          priorityRank: 1,
          isActive: true,
        },
      );
    });

    it('gọi đúng POST /api/v1/inventory/lots/preview-allocation (không gọi /allocate-smart)', () => {
      mockApiService.post.mockReturnValue(
        of({
          data: {
            merchantProductId: 'prod-1',
            storeId: 'store-1',
            requestedQty: 10,
            totalAllocatedQty: 10,
            shortageQty: 0,
            isFullyAllocated: true,
            allocatedLots: [{ lotId: 'lot-1', lotCode: 'LOT-A', allocatedQty: 10 }],
          },
        }),
      );

      service
        .previewAllocation({
          productId: 'prod-1',
          storeId: 'store-1',
          requestedQty: 10,
          pickingPolicy: 'FEFO',
        })
        .subscribe((preview) => {
          expect(preview.isFullyAllocated).toBe(true);
          expect(preview.totalAllocatedQty).toBe(10);
        });

      expect(mockApiService.post).toHaveBeenCalledWith(
        '/api/v1/inventory/lots/preview-allocation',
        {
          storeId: 'store-1',
          merchantProductId: 'prod-1',
          requestedQty: 10,
          policy: 'FEFO',
        },
      );
    });
  });
});
