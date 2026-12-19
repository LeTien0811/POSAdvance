import { describe, expect, it } from 'vitest';
import { MerchantProductsPage } from '../merchant-products/merchant-products.page';
import { ProductListPage } from './product-list.page';

describe('ProductListPage alias Đợt 3B Commit 4', () => {
  it('trỏ về feature merchant-products dùng chung ba ngữ cảnh', () => {
    expect(ProductListPage).toBe(MerchantProductsPage);
  });
});
