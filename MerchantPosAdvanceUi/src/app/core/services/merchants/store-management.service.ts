import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { PageQuery, PageResult, SpringPageResponse } from '../../models/pagination.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

export type StoreStatus = 'ACTIVE' | 'INACTIVE' | 'PENDING';

/**
 * Phản hồi chi tiết cửa hàng từ Backend MerchantService
 * Tương ứng với Java entity: com.example.MerchantService.store.response.StoreResponse
 */
export interface StoreResponse {
  storeId: string;
  merchantId?: string;
  storeName: string;
  storeAddress: string;
  storePhone: string;
  storeType: string;
  status: StoreStatus | string;
  receiptHeader?: string;
  receiptFooter?: string;
  timeZoneId?: string;
  storeVersion?: number;
  createdAt?: string;
  updatedAt?: string;

  // Frontend helper properties (đảm bảo tính tương thích UI Clean Architecture)
  id?: string;
  name?: string;
  code?: string;
  address?: string;
  phone?: string;
  managerName?: string;
  totalStaff?: number;
  activeStaff?: number;
  inactiveStaff?: number;
}

/**
 * Alias tương thích ngược cho StoreResponse
 */
export type StoreItem = StoreResponse;

export interface CreateStoreRequest {
  storeCode?: string;
  storeName?: string;
  storeAddress?: string;
  storePhone?: string;
  storeType?: string;
  receiptHeader?: string;
  receiptFooter?: string;
  timeZoneId?: string;
  // Compatibility fields
  name?: string;
  code?: string;
  address?: string;
  phone?: string;
  managerName?: string;
}

export interface UpdateStoreRequest {
  storeName?: string;
  storeAddress?: string;
  storePhone?: string;
  storeType?: string;
  receiptHeader?: string;
  receiptFooter?: string;
  timeZoneId?: string;
  status?: StoreStatus | string;
  // Compatibility fields
  name?: string;
  code?: string;
  address?: string;
  phone?: string;
  managerName?: string;
}

export interface ApiResponse<T> {
  success: boolean;
  message?: string;
  data: T;
}

@Injectable({
  providedIn: 'root',
})
export class StoreManagementService {
  private readonly apiService = inject(ApiService);

  /**
   * Endpoint cấu hình sẵn cho Store Management
   * Khớp với backend controller: /api/v1/stores
   */
  private readonly baseUrl = '/api/v1/stores';

  /**
   * Trích xuất dữ liệu từ response envelope { success, message, data } hoặc dữ liệu trực tiếp
   */
  private unwrapData<T>(response: ApiResponse<T> | T): T {
    if (response && typeof response === 'object' && 'data' in response) {
      return (response as ApiResponse<T>).data;
    }
    return response as T;
  }

  /**
   * Chuẩn hóa dữ liệu trả về từ Backend StoreResponse sang StoreItem để UI hiển thị mượt mà
   */
  private normalizeStore(store: StoreResponse): StoreResponse {
    if (!store) return store;
    return {
      ...store,
      id: store.id || store.storeId,
      code: store.code || store.storeId,
      name: store.name || store.storeName,
      address: store.address || store.storeAddress,
      phone: store.phone || store.storePhone,
    };
  }

  /**
   * Lấy danh sách cửa hàng có phân trang, tìm kiếm và lọc từ backend
   */
  getStoresPaged(query: PageQuery, includeInactive = false): Observable<PageResult<StoreResponse>> {
    const paging = PrimeTableAdapter.toHttpParams(query);
    const params = includeInactive ? { ...paging, includeInactive: 'true' } : paging;
    return this.apiService
      .get<ApiResponse<SpringPageResponse<StoreResponse> | StoreResponse[]> | SpringPageResponse<StoreResponse> | StoreResponse[]>(
        this.baseUrl,
        params,
      )
      .pipe(
        map((res) => {
          const pageResult = PrimeTableAdapter.toPageResult<StoreResponse>(res, query.page, query.size);
          return {
            ...pageResult,
            items: pageResult.items.map((s) => this.normalizeStore(s)),
          };
        }),
      );
  }

  /**
   * Lấy danh sách toàn bộ cửa hàng thuộc Merchant
   */
  getStores(): Observable<StoreResponse[]> {
    return this.apiService
      .get<ApiResponse<SpringPageResponse<StoreResponse> | StoreResponse[]> | SpringPageResponse<StoreResponse> | StoreResponse[]>(this.baseUrl)
      .pipe(
        map((res) => {
          const raw = this.unwrapData(res);
          let list: StoreResponse[] = [];
          if (Array.isArray(raw)) {
            list = raw;
          } else if (raw && typeof raw === 'object' && 'content' in raw && Array.isArray((raw as SpringPageResponse<StoreResponse>).content)) {
            list = (raw as SpringPageResponse<StoreResponse>).content;
          }
          return list.map((s) => this.normalizeStore(s));
        }),
      );
  }

  /**
   * Lấy thông tin chi tiết một cửa hàng
   */
  getStoreById(storeId: string): Observable<StoreResponse> {
    return this.apiService
      .get<ApiResponse<StoreResponse> | StoreResponse>(`${this.baseUrl}/${storeId}`)
      .pipe(map((res) => this.normalizeStore(this.unwrapData(res))));
  }

  /**
   * Tạo mới một cửa hàng
   */
  createStore(payload: CreateStoreRequest): Observable<StoreResponse> {
    const body = {
      storeCode: payload.storeCode || payload.code,
      storeName: payload.storeName || payload.name,
      storeAddress: payload.storeAddress || payload.address,
      storePhone: payload.storePhone || payload.phone,
      storeType: payload.storeType,
      receiptHeader: payload.receiptHeader || '',
      receiptFooter: payload.receiptFooter || '',
      ...payload,
    };
    return this.apiService
      .post<ApiResponse<StoreResponse> | StoreResponse>(this.baseUrl, body)
      .pipe(map((res) => this.normalizeStore(this.unwrapData(res))));
  }

  /**
   * Cập nhật thông tin cửa hàng
   */
  updateStore(storeId: string, payload: UpdateStoreRequest): Observable<StoreResponse> {
    const body = {
      storeName: payload.storeName || payload.name,
      storeAddress: payload.storeAddress || payload.address,
      storePhone: payload.storePhone || payload.phone,
      storeType: payload.storeType,
      receiptHeader: payload.receiptHeader,
      receiptFooter: payload.receiptFooter,
      timeZoneId: payload.timeZoneId,
      ...payload,
    };
    return this.apiService
      .put<ApiResponse<StoreResponse> | StoreResponse>(`${this.baseUrl}/${storeId}`, body)
      .pipe(map((res) => this.normalizeStore(this.unwrapData(res))));
  }

  /**
   * Tạm ngưng hoặc tái kích hoạt cửa hàng
   */
  toggleStoreStatus(
    storeId: string,
    status: StoreStatus | string,
    reason?: string,
  ): Observable<StoreResponse> {
    return this.apiService
      .patch<ApiResponse<StoreResponse> | StoreResponse>(`${this.baseUrl}/${storeId}/status`, {
        status,
        reason,
      })
      .pipe(map((res) => this.normalizeStore(this.unwrapData(res))));
  }
}
