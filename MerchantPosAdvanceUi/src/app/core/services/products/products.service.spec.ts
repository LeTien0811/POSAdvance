import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { ProductMutationValidationError, ProductService } from './products.service';

describe('ProductService (Gate04-A mutation HTTP)', () => {
  function setup(api: Partial<ApiService>): ProductService {
    TestBed.configureTestingModule({ providers: [
      { provide: ApiService, useValue: api },
      { provide: NGXLogger, useValue: { error: () => undefined, warn: () => undefined } },
    ] });
    return TestBed.inject(ProductService);
  }

  it('đọc danh sách qua pricing-management thật và map DTO', (done) => {
    const get = jasmine.createSpy('get').and.returnValue(of({ data: {
      content: [{ productId: 'p1', productName: 'Cà phê', sku: 'CF1', unitCode: 'PCS',
        categoryId: 'c1', productStatus: 'ACTIVE' }], totalElements: 1 } }));
    setup({ get } as Partial<ApiService>).fetchProducts().subscribe((items) => {
      expect(get.calls.mostRecent().args[0]).toBe('/api/v1/pricing-management/prices');
      expect(items[0].name).toBe('Cà phê');
      done();
    });
  });

  it('tạo qua POST /api/v1/products, map taxProfileCode sang vatClassification, không gửi storeId', (done) => {
    const post = jasmine.createSpy('post').and.returnValue(of({ data: {
      productId: 'p9', categoryId: 'c1', status: 'ACTIVE' } }));
    setup({ post } as Partial<ApiService>)
      .createProduct({ name: 'Cà phê', categoryId: 'c1', unitCode: 'PCS', storeId: 's1',
        taxProfileCode: 'VAT_8', initialPricing: { baseSalePrice: 25000 } })
      .subscribe((created) => {
        expect(post.calls.mostRecent().args[0]).toBe('/api/v1/products');
        const body = post.calls.mostRecent().args[1];
        expect(body.vatClassification).toBe('RATE_8');
        expect(body.initialPrice).toBe(25000);
        expect(body.storeId).toBeUndefined();
        expect(body.merchantId).toBeUndefined();
        expect(created.id).toBe('p9');
        done();
      });
  });

  it('thiếu phân loại VAT thì báo lỗi rõ, không gọi API và không tự mặc định thuế', (done) => {
    const post = jasmine.createSpy('post');
    setup({ post } as Partial<ApiService>)
      .createProduct({ name: 'X', categoryId: 'c1', unitCode: 'PCS',
        initialPricing: { baseSalePrice: 1000 } })
      .subscribe({ error: (error: ProductMutationValidationError) => {
        expect(error.code).toBe('PRODUCT_MUTATION_INVALID_INPUT');
        expect(post).not.toHaveBeenCalled();
        done();
      } });
  });

  it('sửa qua PUT chỉ gửi trường backend ghi được, bỏ category/unitCode', (done) => {
    const put = jasmine.createSpy('put').and.returnValue(of({ data: {
      productId: 'p1', name: 'Trà', status: 'ACTIVE' } }));
    setup({ put } as Partial<ApiService>)
      .updateProduct('p1', { name: 'Trà', categoryId: 'c2', unitCode: 'BOX', status: 'ACTIVE' })
      .subscribe(() => {
        expect(put.calls.mostRecent().args[0]).toBe('/api/v1/products/p1');
        expect(put.calls.mostRecent().args[1]).toEqual({ name: 'Trà', status: 'ACTIVE' });
        done();
      });
  });

  it('xóa là ngừng hoạt động qua PATCH /inactive, không hard-delete', (done) => {
    const patch = jasmine.createSpy('patch').and.returnValue(of({ data: {
      productId: 'p1', status: 'INACTIVE' } }));
    setup({ patch } as Partial<ApiService>).deleteProduct('p1').subscribe((message) => {
      expect(patch.calls.mostRecent().args[0]).toBe('/api/v1/products/p1/inactive');
      expect(message).toContain('ngừng hoạt động');
      done();
    });
  });

  it('403 hiển thị access-denied thay vì danh sách rỗng giả', (done) => {
    const service = setup({ get: () => throwError(() => ({ status: 403 })) } as Partial<ApiService>);
    service.fetchProducts().subscribe({ error: () => {
      expect(service.accessDenied()).toBe(true);
      done();
    } });
  });
});
