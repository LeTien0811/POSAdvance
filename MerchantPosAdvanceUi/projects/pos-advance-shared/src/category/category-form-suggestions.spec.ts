import { describe, expect, it } from 'vitest';
import {
  CATEGORY_ACTIVITY_CODE_OPTIONS,
  suggestCategoryCode,
} from './category-form-suggestions';

describe('suggestCategoryCode', () => {
  it('bỏ dấu tiếng Việt, viết hoa và nối gạch dưới', () => {
    expect(suggestCategoryCode('Đồ uống lạnh')).toBe('DO_UONG_LANH');
    expect(suggestCategoryCode('  Cà phê & Trà sữa! ')).toBe('CA_PHE_TRA_SUA');
  });

  it('thêm tiền tố SYS_ cho hệ thống, không nhân đôi tiền tố', () => {
    expect(suggestCategoryCode('Đồ uống', 'SYS_')).toBe('SYS_DO_UONG');
    expect(suggestCategoryCode('SYS Đồ uống', 'SYS_')).toBe('SYS_DO_UONG');
    expect(suggestCategoryCode('', 'SYS_')).toBe('SYS_');
  });

  it('mã Chuỗi Kinh Doanh không bắt đầu SYS_ và không quá 64 ký tự', () => {
    expect(suggestCategoryCode('SYS Đồ uống')).toBe('DM_SYS_DO_UONG');
    expect(suggestCategoryCode('a'.repeat(80)).length).toBe(64);
    expect(suggestCategoryCode('!!!')).toBe('');
  });

  it('có danh sách mã ngành mẫu để chọn, vẫn cho nhập tay', () => {
    expect(CATEGORY_ACTIVITY_CODE_OPTIONS.map((option) => option.code))
      .toContain('FNB');
    expect(CATEGORY_ACTIVITY_CODE_OPTIONS.length).toBeGreaterThan(1);
  });
});
