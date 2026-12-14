import { HttpContextToken } from '@angular/common/http';

/** Đánh dấu HTTP request kiểm tra phiên âm thầm trên trang công khai (không tự redirect hay bật toast lỗi). */
export const SILENT_AUTH_CHECK = new HttpContextToken<boolean>(() => false);
