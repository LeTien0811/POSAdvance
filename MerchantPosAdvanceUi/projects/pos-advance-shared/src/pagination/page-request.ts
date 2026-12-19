/** Giới hạn kích thước trang khớp hợp đồng Backend hiện tại (1..100). */
export const MIN_PAGE_SIZE = 1;
export const MAX_PAGE_SIZE = 100;
export const DEFAULT_PAGE_SIZE = 20;

export interface PageRequest {
  readonly page: number;
  readonly size: number;
  readonly sort?: string;
}

/** Chuẩn hóa tham số phân trang trước khi gọi API, không suy diễn nghiệp vụ. */
export function normalizePageRequest(request: Partial<PageRequest>): PageRequest {
  const page = Math.max(0, Math.floor(request.page ?? 0));
  const size = Math.min(
    MAX_PAGE_SIZE,
    Math.max(MIN_PAGE_SIZE, Math.floor(request.size ?? DEFAULT_PAGE_SIZE)),
  );
  return request.sort ? { page, size, sort: request.sort } : { page, size };
}

import { Observable, defer, of, switchMap, throwError } from 'rxjs';

/** Lỗi nạp đa trang không trọn: khóa lưu, người dùng thử nạp lại. */
export const INCOMPLETE_PAGE_LOAD = 'INCOMPLETE_PAGE_LOAD';

/** Một trang kết quả kèm tổng số bản ghi phía Backend. */
export interface PageResult<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/**
 * Nạp trọn mọi trang của một danh sách phân trang phía server, dùng
 * chung hai portal. Dừng khi đã đủ tổng; trang rỗng bất thường khi
 * chưa đủ tổng là nạp thiếu (ném INCOMPLETE_PAGE_LOAD) thay vì lặp vô
 * hạn hoặc âm thầm thiếu dữ liệu. Khử trùng theo khóa để trang chồng
 * lấn không nhân đôi lựa chọn. Hủy đăng ký hủy cả chuỗi nạp.
 */
export function collectAllPages<T>(
  fetchPage: (page: number) => Observable<PageResult<T>>,
  keyOf: (item: T) => string,
): Observable<T[]> {
  const step = (page: number, collected: Map<string, T>): Observable<T[]> =>
    fetchPage(page).pipe(
      switchMap((result) => {
        for (const row of result.rows) {
          const key = keyOf(row);
          if (!collected.has(key)) collected.set(key, row);
        }
        if (result.rows.length > 0 && collected.size < result.total) {
          if (page >= 1000) return throwError(() => new Error(INCOMPLETE_PAGE_LOAD));
          return step(page + 1, collected);
        }
        if (collected.size < result.total) {
          return throwError(() => new Error(INCOMPLETE_PAGE_LOAD));
        }
        return of([...collected.values()]);
      }),
    );
  return defer(() => step(0, new Map<string, T>()));
}
