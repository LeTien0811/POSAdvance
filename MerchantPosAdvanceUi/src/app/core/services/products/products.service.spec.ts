import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of, throwError } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { ProductService } from './products.service';

describe('ProductService (Gate04-A mutation HTTP)', () => {
  function setup(api: Partial<ApiService>): ProductService {
    TestBed.configureTestingModule({ providers: [
      { provide: ApiService, useValue: api },
      { provide: NGXLogger, useValue: { error: vi.fn(), warn: vi.fn() } },
    ] });
    return TestBed.inject(ProductService);
  }
  it('đọc danh sách qua pricing-management thật và map DTO', async () => {
    const get = vi.fn().mockReturnValue(of({ data: { content: [{ productId: 'p1',
      productName: 'Cà phê', sku: 'CF1', unitCode: 'PCS', categoryId: 'c1', productStatus: 'ACTIVE' }], totalElements: 1 } }));
    const items = await firstValueFrom(setup({ get }).fetchProducts());
    expect(get.mock.calls[0][0]).toBe('/api/v1/pricing-management/prices');
    expect(items[0].name).toBe('Cà phê');
  });
  it('tạo qua /api/v1/products, giữ VAT và không gửi tenant/store ID', async () => {
    const post = vi.fn().mockReturnValue(of({ data: { productId: 'p9', categoryId: 'c1', status: 'ACTIVE' } }));
    const created = await firstValueFrom(setup({ post }).createProduct({
      name: 'Cà phê', categoryId: 'c1', unitCode: 'PCS', storeId: 's1',
      taxProfileCode: 'VAT_8', initialPricing: { baseSalePrice: 25000 },
    }));
    const [url, body] = post.mock.calls[0];
    expect(url).toBe('/api/v1/products');
    expect(body.vatClassification).toBe('RATE_8');
    expect(body.initialPrice).toBe(25000);
    expect(body).not.toHaveProperty('storeId'); expect(body).not.toHaveProperty('merchantId');
    expect(created.id).toBe('p9');
  });
  it('thiếu phân loại VAT: không gọi API và không tự mặc định thuế', async () => {
    const post = vi.fn();
    await expect(firstValueFrom(setup({ post }).createProduct({
      name: 'X', categoryId: 'c1', unitCode: 'PCS', initialPricing: { baseSalePrice: 1000 },
    }))).rejects.toMatchObject({ code: 'PRODUCT_MUTATION_INVALID_INPUT' });
    expect(post).not.toHaveBeenCalled();
  });
  it('PUT chỉ gửi trường backend ghi được, bỏ category/unitCode', async () => {
    const put = vi.fn().mockReturnValue(of({ data: { productId: 'p1', name: 'Trà', status: 'ACTIVE' } }));
    await firstValueFrom(setup({ put }).updateProduct('p1', { name: 'Trà', categoryId: 'c2', unitCode: 'BOX', status: 'ACTIVE' }));
    expect(put.mock.calls[0]).toEqual(['/api/v1/products/p1', { name: 'Trà', status: 'ACTIVE' }]);
  });
  it('xóa là ngừng hoạt động qua PATCH /inactive, không hard-delete', async () => {
    const patch = vi.fn().mockReturnValue(of({ data: { productId: 'p1', status: 'INACTIVE' } }));
    const message = await firstValueFrom(setup({ patch }).deleteProduct('p1'));
    expect(patch.mock.calls[0]).toEqual(['/api/v1/products/p1/inactive', {}]);
    expect(message).toContain('ngừng hoạt động');
  });
  it('403 hiển thị access-denied thay vì danh sách rỗng giả', async () => {
    const service = setup({ get: () => throwError(() => ({ status: 403 })) } as Partial<ApiService>);
    await expect(firstValueFrom(service.fetchProducts())).rejects.toMatchObject({ status: 403 });
    expect(service.accessDenied()).toBe(true);
  });
});
