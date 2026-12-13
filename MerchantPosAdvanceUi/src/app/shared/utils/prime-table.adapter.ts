import { TableLazyLoadEvent } from 'primeng/table';
import {
  PageQuery,
  PageResult,
  SortOrderDirection,
  SpringPageResponse,
} from '../../core/models/pagination.model';

/**
 * PrimeNG Table Lazy Load Adapter
 * Chuyển đổi hai chiều giữa sự kiện TableLazyLoadEvent của PrimeNG và cấu trúc PageQuery / PageResult
 */
export class PrimeTableAdapter {
  /**
   * Chuyển đổi TableLazyLoadEvent từ p-table thành PageQuery có kiểu rõ ràng
   * @param event Sự kiện (onLazyLoad) từ p-table
   * @param search Từ khóa tìm kiếm tùy chọn
   * @param customFilters Bộ lọc mở rộng ngoài bảng
   * @param pageIndexOffset Độ lệch trang (0 cho Spring Boot 0-indexed, 1 cho các API 1-indexed)
   */
  static toPageQuery(
    event: TableLazyLoadEvent,
    search?: string,
    customFilters?: Record<string, unknown>,
    pageIndexOffset: number = 0,
  ): PageQuery {
    const rows = event.rows && event.rows > 0 ? event.rows : 10;
    const first = event.first !== undefined && event.first !== null ? event.first : 0;
    const page = Math.floor(first / rows) + pageIndexOffset;

    let sortOrder: SortOrderDirection = 'none';
    if (event.sortOrder === 1) {
      sortOrder = 'asc';
    } else if (event.sortOrder === -1) {
      sortOrder = 'desc';
    }

    const sortField = typeof event.sortField === 'string' ? event.sortField : undefined;

    // Chuyển đổi filters nội bộ của PrimeNG thành key-value sạch
    const tableFilters: Record<string, unknown> = {};
    if (event.filters) {
      for (const [key, filterMeta] of Object.entries(event.filters)) {
        if (!filterMeta) continue;
        if (Array.isArray(filterMeta)) {
          const firstConstraint = filterMeta[0];
          if (firstConstraint && firstConstraint.value !== undefined && firstConstraint.value !== null && firstConstraint.value !== '') {
            tableFilters[key] = firstConstraint.value;
          }
        } else if ('value' in filterMeta && filterMeta.value !== undefined && filterMeta.value !== null && filterMeta.value !== '') {
          tableFilters[key] = filterMeta.value;
        }
      }
    }

    const mergedFilters = {
      ...tableFilters,
      ...(customFilters || {}),
    };

    return {
      page,
      size: rows,
      sortField,
      sortOrder: sortOrder !== 'none' ? sortOrder : undefined,
      search: search?.trim() || undefined,
      filters: Object.keys(mergedFilters).length > 0 ? mergedFilters : undefined,
    };
  }

  /**
   * Chuyển PageQuery thành query parameters chuẩn để gửi qua HttpClient
   */
  static toHttpParams(query: PageQuery): Record<string, string | number> {
    const params: Record<string, string | number> = {
      page: query.page,
      size: query.size,
    };

    if (query.sortField && query.sortOrder) {
      params['sort'] = `${query.sortField},${query.sortOrder}`;
    }

    if (query.search) {
      params['q'] = query.search;
    }

    if (query.filters) {
      for (const [k, v] of Object.entries(query.filters)) {
        if (v !== undefined && v !== null && v !== '') {
          params[k] = String(v);
        }
      }
    }

    return params;
  }

  /**
   * Trích xuất mảng dữ liệu an toàn từ response API (hỗ trợ envelope { success, data }, Spring Page, items hoặc raw array)
   * Luôn đảm bảo trả về mảng hợp lệ, không bao giờ trả về null, undefined hay object gây lỗi Symbol.iterator
   */
  static extractArray<T>(response: unknown): T[] {
    if (!response) {
      return [];
    }

    if (Array.isArray(response)) {
      return response as T[];
    }

    let raw = response;
    // Envelope { success, data, ... }
    if (typeof response === 'object' && response !== null && 'data' in (response as Record<string, unknown>)) {
      raw = (response as { data: unknown }).data;
      if (Array.isArray(raw)) {
        return raw as T[];
      }
    }

    // Spring Data Page hoặc object có thuộc tính content: { content: [...] }
    if (raw && typeof raw === 'object' && 'content' in (raw as Record<string, unknown>)) {
      const content = (raw as { content: unknown }).content;
      if (Array.isArray(content)) {
        return content as T[];
      }
    }

    // Object có thuộc tính items: { items: [...] }
    if (raw && typeof raw === 'object' && 'items' in (raw as Record<string, unknown>)) {
      const items = (raw as { items: unknown }).items;
      if (Array.isArray(items)) {
        return items as T[];
      }
    }

    return [];
  }

  /**
   * Chuẩn hóa mọi response backend (Spring Page, Envelope hoặc Array) thành PageResult<T> nhất quán
   */
  static toPageResult<T>(
    response: unknown,
    fallbackPage: number = 0,
    fallbackSize: number = 10,
  ): PageResult<T> {
    if (!response) {
      return {
        items: [],
        totalElements: 0,
        page: fallbackPage,
        size: fallbackSize,
        totalPages: 0,
      };
    }

    // 1. Kiểm tra envelope { success, data }
    let raw = response;
    if (typeof response === 'object' && 'data' in (response as Record<string, unknown>)) {
      raw = (response as { data: unknown }).data;
    }

    // 2. Định dạng Spring Data Page<T>: { content: T[], totalElements, totalPages, number, size }
    if (raw && typeof raw === 'object' && 'content' in (raw as Record<string, unknown>)) {
      const pageData = raw as SpringPageResponse<T>;
      return {
        items: Array.isArray(pageData.content) ? pageData.content : [],
        totalElements: typeof pageData.totalElements === 'number' ? pageData.totalElements : (pageData.content?.length || 0),
        page: typeof pageData.number === 'number' ? pageData.number : fallbackPage,
        size: typeof pageData.size === 'number' ? pageData.size : fallbackSize,
        totalPages: typeof pageData.totalPages === 'number' ? pageData.totalPages : 1,
      };
    }

    // 3. Định dạng Array thông thường: T[] (trường hợp API chưa hỗ trợ phân trang backend)
    if (Array.isArray(raw)) {
      return {
        items: raw as T[],
        totalElements: raw.length,
        page: fallbackPage,
        size: fallbackSize,
        totalPages: Math.ceil(raw.length / fallbackSize) || 1,
      };
    }

    return {
      items: [],
      totalElements: 0,
      page: fallbackPage,
      size: fallbackSize,
      totalPages: 0,
    };
  }
}
