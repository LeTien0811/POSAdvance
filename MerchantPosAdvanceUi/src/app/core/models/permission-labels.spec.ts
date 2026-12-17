import { permissionLabel, permissionDescription, permissionScopeLabel } from './permission-labels';
describe('permission-labels (DEC-QA-16)', () => {
  it('không dùng description=code làm nhãn', () => {
    expect(permissionLabel({code:'CUSTOMER_DIRECTORY',resource:'CUSTOMER',action:'DIRECTORY',description:'CUSTOMER_DIRECTORY'})).toBe('Xem danh sách khách hàng');
  });
  it('mô tả trùng nhãn thì ẩn', () => {
    expect(permissionDescription({code:'X_READ',resource:'ORDER',action:'READ',description:'Xem — Bán hàng & Đơn hàng'})).toBeNull();
  });
  it('nhãn phạm vi tiếng Việt', () => { expect(permissionScopeLabel('GROUP')).toContain('Nhóm'); });
});
