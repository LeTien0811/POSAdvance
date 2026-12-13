import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ProductAdoptionService } from './product-adoption.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { ProductAdoptionRequest } from '../../../shared/interfaces/product-adoption.interface';

describe('ProductAdoptionService - Product V2 Adoption & Price Sync', () => {
  let service: ProductAdoptionService;
  let mockApiService: any;
  let mockLogger: any;

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
    };

    mockLogger = {
      debug: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        ProductAdoptionService,
        { provide: ApiService, useValue: mockApiService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(ProductAdoptionService);
  });

  it('gọi đúng endpoint khi xem trước tiếp nhận sản phẩm (previewAdoption)', () => {
    mockApiService.get.mockReturnValue(
      of({
        sourceProductId: 'prod-1',
        productName: 'Bánh mì ngọt',
        merchantBasePrice: 20000,
        recommendedStorePrice: 22000,
      }),
    );

    service.previewAdoption('prod-1', 'store-1').subscribe((preview) => {
      expect(preview.sourceProductId).toBe('prod-1');
      expect(preview.merchantBasePrice).toBe(20000);
    });

    expect(mockApiService.get).toHaveBeenCalledWith(
      '/api/v1/products/adoption/preview',
      {
        sourceProductId: 'prod-1',
        targetStoreId: 'store-1',
      },
    );
  });

  it('gửi đúng yêu cầu tiếp nhận sản phẩm kèm cấu hình tracking mode và giá cục bộ', () => {
    const req: ProductAdoptionRequest = {
      sourceProductId: 'prod-1',
      targetStoreId: 'store-1',
      localBasePrice: 22000,
      trackingMode: 'QUANTITY_TRACKED',
      initialStockQty: 50,
      isSellableImmediately: true,
    };

    mockApiService.post.mockReturnValue(
      of({ success: true, productId: 'store-prod-1', message: 'Thành công' }),
    );

    service.adoptProduct(req).subscribe((res) => {
      expect(res.success).toBe(true);
      expect(res.productId).toBe('store-prod-1');
    });

    expect(mockApiService.post).toHaveBeenCalledWith(
      '/api/v1/products/adoption',
      req,
    );
  });

  it('lấy danh sách chênh lệch giá giữa Merchant và Store (getPriceSyncDiffs)', () => {
    mockApiService.get.mockReturnValue(
      of([
        {
          productId: 'prod-1',
          productName: 'Bánh mì ngọt',
          currentStorePrice: 22000,
          sourceMerchantPrice: 25000,
          priceDifference: 3000,
          hasPendingUpdate: true,
        },
      ]),
    );

    service.getPriceSyncDiffs('store-1').subscribe((diffs) => {
      expect(diffs.length).toBe(1);
      expect(diffs[0].hasPendingUpdate).toBe(true);
      expect(diffs[0].priceDifference).toBe(3000);
    });

    expect(mockApiService.get).toHaveBeenCalledWith(
      '/api/v1/pricing-management/sync-diff',
      { storeId: 'store-1' },
    );
  });

  it('gửi quyết định phê duyệt / từ chối đồng bộ giá (resolvePriceSync)', () => {
    mockApiService.post.mockReturnValue(of({ success: true, message: 'Đã cập nhật giá' }));

    service
      .resolvePriceSync({
        productId: 'prod-1',
        storeId: 'store-1',
        action: 'APPROVE',
        overridePrice: 25000,
      })
      .subscribe((res) => {
        expect(res.success).toBe(true);
      });

    expect(mockApiService.post).toHaveBeenCalledWith(
      '/api/v1/pricing-management/sync-diff/resolve',
      {
        productId: 'prod-1',
        storeId: 'store-1',
        action: 'APPROVE',
        overridePrice: 25000,
      },
    );
  });
});
