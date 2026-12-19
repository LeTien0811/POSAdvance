import { describe, expect, it } from 'vitest';
import { productImageThumbnailUrl } from './product-image-thumbnail';

describe('productImageThumbnailUrl (Media Đợt 2)', () => {
  it('chèn c_fill,f_auto,q_auto sau upload trước version', () => {
    expect(productImageThumbnailUrl(
      'https://res.cloudinary.com/demo/image/upload/v123/posadvance/system/products/abc.jpg',
    )).toBe(
      'https://res.cloudinary.com/demo/image/upload/c_fill,w_200,h_200,f_auto,q_auto/v123/posadvance/system/products/abc.jpg',
    );
  });

  it('không chèn đúp khi đã có transformation', () => {
    const url = 'https://res.cloudinary.com/demo/image/upload/c_fill,w_100,h_100,f_auto,q_auto/v1/a.jpg';
    expect(productImageThumbnailUrl(url)).toBe(url);
  });

  it('URL ngoài Cloudinary, http, host giả và URL hỏng giữ nguyên', () => {
    for (const url of [
      'https://example.com/image/upload/v1/a.jpg',
      'http://res.cloudinary.com/demo/image/upload/v1/a.jpg',
      'https://res.cloudinary.com.evil.example/demo/image/upload/v1/a.jpg',
      'https://example.com/redirect?u=res.cloudinary.com/image/upload/a.jpg',
      'not-a-url',
    ]) {
      expect(productImageThumbnailUrl(url)).toBe(url);
    }
  });

  it('kích thước tùy chọn', () => {
    expect(productImageThumbnailUrl(
      'https://res.cloudinary.com/demo/image/upload/abc.png', 80, 60,
    )).toContain('c_fill,w_80,h_60,f_auto,q_auto');
  });
});
