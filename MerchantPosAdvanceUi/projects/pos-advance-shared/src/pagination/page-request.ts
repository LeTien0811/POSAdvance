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
