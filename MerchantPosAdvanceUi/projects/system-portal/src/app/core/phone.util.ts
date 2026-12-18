/**
 * Chuẩn hóa số điện thoại Việt Nam dùng chung (MB-04, tái dùng MB-06).
 * Thứ tự khớp Backend MB-01/MB-03: bỏ khoảng trắng và ký tự phân cách
 * [\s.\-()] → +840/+84 thành 0 → rỗng thành null.
 */
export function normalizePhone(raw: string | null | undefined): string | null {
  if (raw == null) return null;
  let value = raw.replace(/[\s.\-()]/g, '');
  if (value.startsWith('+840')) value = '0' + value.slice(4);
  else if (value.startsWith('+84')) value = '0' + value.slice(3);
  return value === '' ? null : value;
}

/** Di động Việt Nam: 0 + đầu số 3/5/7/8/9 + 8 chữ số. */
export function isValidVietnamMobile(normalized: string | null): boolean {
  return normalized !== null && /^0(3|5|7|8|9)\d{8}$/.test(normalized);
}
