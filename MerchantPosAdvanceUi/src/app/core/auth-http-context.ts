import { HttpContextToken } from '@angular/common/http';

/** Đánh dấu HTTP request kiểm tra phiên âm thầm trên trang công khai (không tự redirect hay bật toast lỗi). */
export const SILENT_AUTH_CHECK = new HttpContextToken<boolean>(() => false);

/** WC-03: bỏ header ngữ cảnh cho lệnh tải lại từ modal xác thực lại. */
export const SKIP_WORKSPACE_CONTEXT = new HttpContextToken<boolean>(() => false);
export interface WorkspaceContextTarget { type: string; id: string; }
/** WC-03: header đích truyền riêng request kiểm chứng khi chuyển workspace nguyên tử. */
export const WORKSPACE_CONTEXT_TARGET = new HttpContextToken<WorkspaceContextTarget | null>(() => null);
