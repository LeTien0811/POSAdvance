import { isValidVietnamMobile, normalizePhone } from './phone.util';

describe('phone.util', () => {
  it('chuẩn hóa +840/+84 và dấu phân cách', () => {
    expect(normalizePhone('+840912 345-678')).toBe('0912345678');
    expect(normalizePhone('+84.912.345.678')).toBe('0912345678');
    expect(normalizePhone('(0912) 345 678')).toBe('0912345678');
  });
  it('rỗng hoặc chỉ dấu phân cách thành null', () => {
    expect(normalizePhone('')).toBeNull();
    expect(normalizePhone('---')).toBeNull();
    expect(normalizePhone(null)).toBeNull();
  });
  it('kiểm tra di động Việt Nam', () => {
    expect(isValidVietnamMobile('0912345678')).toBe(true);
    expect(isValidVietnamMobile('0212345678')).toBe(false);
    expect(isValidVietnamMobile(null)).toBe(false);
  });
});
