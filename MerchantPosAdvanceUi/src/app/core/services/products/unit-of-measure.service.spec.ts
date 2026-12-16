import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { ApiService } from '../systems/api.service';
import {
  formatConversionPreview,
  ProductKindCapability,
  resolveDefaultProductKind,
  UnitOfMeasureService,
} from './unit-of-measure.service';

describe('UnitOfMeasureService & CP-02 helpers', () => {
  it('tự động chọn GOODS / SERVICE theo capability GOODS_ONLY, SERVICE_ONLY, MIXED, UNCONFIGURED', () => {
    const goodsOnly: ProductKindCapability = {
      mode: 'GOODS_ONLY', configured: true, allowedKinds: ['GOODS'], defaultKind: 'GOODS', activityGroupCodes: ['SALES'],
    };
    const serviceOnly: ProductKindCapability = {
      mode: 'SERVICE_ONLY', configured: true, allowedKinds: ['SERVICE'], defaultKind: 'SERVICE', activityGroupCodes: ['SERVICE'],
    };
    const mixed: ProductKindCapability = {
      mode: 'MIXED', configured: true, allowedKinds: ['GOODS', 'SERVICE'], defaultKind: null, activityGroupCodes: ['SALES', 'SERVICE'],
    };
    const unconfigured: ProductKindCapability = {
      mode: 'UNCONFIGURED', configured: false, allowedKinds: [], defaultKind: null, activityGroupCodes: [],
    };

    expect(resolveDefaultProductKind(goodsOnly)).toBe('GOODS');
    expect(resolveDefaultProductKind(serviceOnly)).toBe('SERVICE');
    expect(resolveDefaultProductKind(mixed)).toBe('');
    expect(resolveDefaultProductKind(unconfigured)).toBe('');
  });

  it('định dạng xem trước quy đổi số lượng chính xác cho SME', () => {
    expect(formatConversionPreview('Thùng', 24, 'Chai')).toBe('1 Thùng = 24 Chai');
    expect(formatConversionPreview('Lốc', 6, 'BOTTLE')).toBe('1 Lốc = 6 BOTTLE');
    expect(formatConversionPreview('Hộp', 0, 'Cái')).toBe('');
    expect(formatConversionPreview('Hộp', -5, 'Cái')).toBe('');
  });

  it('gọi đúng endpoint danh mục đơn vị chuẩn, quy đổi theo sản phẩm và tiếp nhận template SYSTEM', () => {
    const apiMock = {
      get: vi.fn().mockImplementation((url: string) => {
        if (url === '/api/v1/units') {
          return of({ data: [{ code: 'BOTTLE', displayName: 'Chai', symbol: 'chai', unitGroup: 'PACKAGING', status: 'ACTIVE', decimalPrecision: 0, allowFractional: false, version: 0 }] });
        }
        if (url === '/api/v1/products/capabilities') {
          return of({ data: { mode: 'GOODS_ONLY', configured: true, allowedKinds: ['GOODS'], defaultKind: 'GOODS', activityGroupCodes: ['SALES'] } });
        }
        if (url === '/api/v1/products/templates') {
          return of({ data: [{ templateId: 'tpl-1', name: 'Nước suối', unitCode: 'BOTTLE', status: 'ACTIVE', alreadyAdopted: false }] });
        }
        return of({ data: [] });
      }),
      post: vi.fn().mockReturnValue(of({ data: { id: 'conv-1', productId: 'p-1', sellingUnitCode: 'CARTON', conversionFactor: 24, status: 'ACTIVE', version: 0 } })),
      put: vi.fn().mockReturnValue(of({ data: { id: 'conv-1', status: 'INACTIVE', version: 1 } })),
    };

    TestBed.configureTestingModule({
      providers: [
        UnitOfMeasureService,
        { provide: ApiService, useValue: apiMock },
      ],
    });
    const service = TestBed.inject(UnitOfMeasureService);

    let unitsCount = 0;
    service.listCanonicalUnits({ includeInactive: false }).subscribe((u) => (unitsCount = u.length));
    expect(unitsCount).toBe(1);
    expect(apiMock.get).toHaveBeenCalledWith('/api/v1/units', { includeInactive: false });

    let mode = '';
    service.getProductCapabilities().subscribe((c) => (mode = c.mode));
    expect(mode).toBe('GOODS_ONLY');

    let convFactor = 0;
    service.createProductConversion('p-1', { sellingUnitCode: 'CARTON', conversionFactor: 24 })
      .subscribe((c) => (convFactor = c.conversionFactor));
    expect(convFactor).toBe(24);
    expect(apiMock.post).toHaveBeenCalledWith('/api/v1/products/p-1/units', { sellingUnitCode: 'CARTON', conversionFactor: 24 });

    let tplCount = 0;
    service.listSystemTemplates().subscribe((t) => (tplCount = t.length));
    expect(tplCount).toBe(1);
  });
});
