import { map, timeout } from 'rxjs/operators';
import {
  StockReceiptDraftRequest,
  StockReceiptResult,
  StockTransferRequest,
  StockTransferResponse,
  StockIssueRequest,
  StockIssueResponse,
  StockTakeRequest,
  StockTakeResponse,
  StockLotItem,
  StoreLotPriorityItem,
  LotAllocationPreviewResult,
  StockDailyCloseRequest,
  StockDailyCloseResponse,
} from '../../../shared/interfaces/inventory-management.interface';
import { StoreProductManagementItem } from '../../../shared/interfaces/product-management.interface';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, catchError, of, throwError } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  InventoryRowDto,
  InventoryMatrixRowDto,
  UnifiedStockDocumentDto,
  UnifiedStockDocumentDetailDto,
  StockDocumentType,
} from '../../../shared/interfaces/inventory-management.interface';

@Injectable({
  providedIn: 'root',
})
export class InventoryManagementService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  getReceiptProducts(storeId: string, keyword: string) {
    return this.apiService.get<{ data: { content: StoreProductManagementItem[] } }>('/api/v1/products', { view: 'STORE', storeId, keyword, page: 0, size: 20 })
      .pipe(timeout(20000), map(res => res.data.content));
  }
  createReceipt(payload: StockReceiptDraftRequest) {
    return this.apiService.post<{ data: StockReceiptResult }>('/api/v1/catalog/stock-receipts', payload).pipe(timeout(20000), map(res => res.data));
  }
  postReceipt(id: string) {
    return this.apiService.post<{ data: StockReceiptResult }>(`/api/v1/catalog/stock-receipts/${encodeURIComponent(id)}/post`, {}).pipe(timeout(20000), map(res => res.data));
  }
  cancelReceipt(id: string) {
    return this.apiService.post<{ data: StockReceiptResult }>(`/api/v1/catalog/stock-receipts/${encodeURIComponent(id)}/cancel`, {}).pipe(timeout(20000), map(res => res.data));
  }
  findReceipt(storeId: string, receiptNo: string) {
    return this.apiService.get<{ data: StockReceiptResult }>('/api/v1/catalog/stock-receipts/by-number', { storeId, receiptNo })
      .pipe(timeout(20000), map(res => res.data), catchError(error => error.status === 404 ? of(null) : throwError(() => error)));
  }

  /**
   * Tạo phiếu xuất chuyển kho mới giữa 2 chi nhánh (POST /api/v1/catalog/stock-transfers)
   */
  createStockTransfer(payload: StockTransferRequest): Observable<StockTransferResponse> {
    return this.apiService
      .post<{ data: StockTransferResponse }>('/api/v1/catalog/stock-transfers', payload)
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : (res as any))),
      );
  }

  /**
   * Xuất kho điều chuyển (POST /api/v1/catalog/stock-transfers/{id}/dispatch)
   */
  dispatchStockTransfer(id: string): Observable<StockTransferResponse> {
    return this.apiService
      .post<{ data: StockTransferResponse }>(`/api/v1/catalog/stock-transfers/${encodeURIComponent(id)}/dispatch`, {})
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : (res as any))),
      );
  }

  /**
   * Nhận hàng điều chuyển tại kho đích (POST /api/v1/catalog/stock-transfers/{id}/receive)
   */
  receiveStockTransfer(id: string): Observable<StockTransferResponse> {
    return this.apiService
      .post<{ data: StockTransferResponse }>(`/api/v1/catalog/stock-transfers/${encodeURIComponent(id)}/receive`, {})
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : (res as any))),
      );
  }

  /**
   * Hủy phiếu điều chuyển (POST /api/v1/catalog/stock-transfers/{id}/cancel)
   */
  cancelStockTransfer(id: string): Observable<StockTransferResponse> {
    return this.apiService
      .post<{ data: StockTransferResponse }>(`/api/v1/catalog/stock-transfers/${encodeURIComponent(id)}/cancel`, {})
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : (res as any))),
      );
  }

  /**
   * Lấy chi tiết phiếu điều chuyển theo ID (GET /api/v1/catalog/stock-transfers/{id})
   */
  getStockTransferById(id: string): Observable<StockTransferResponse> {
    return this.apiService
      .get<{ data: StockTransferResponse }>(`/api/v1/catalog/stock-transfers/${encodeURIComponent(id)}`)
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : (res as any))),
      );
  }

  /**
   * Lấy danh sách phiếu điều chuyển phân trang (GET /api/v1/catalog/stock-transfers)
   */
  getStockTransfersList(params: { page?: number; size?: number }): Observable<any> {
    return this.apiService
      .get<any>('/api/v1/catalog/stock-transfers', params)
      .pipe(
        timeout(20000),
        map((res) => (res && res.data ? res.data : res)),
      );
  }

  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Lấy danh sách tồn kho tổng hợp (Góc nhìn Merchant hoặc Store)
   */
  public getBalances(params: {
    view?: 'MERCHANT' | 'STORE';
    storeId?: string;
    scope?: string;
    categoryId?: string;
    status?: string;
    keyword?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDirection?: string;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/inventory-management/balances', params);
  }

  /**
   * Lấy Ma trận tồn kho so sánh đa chi nhánh (tối đa 10 cửa hàng)
   */
  public getMatrix(params: {
    storeIds: string[];
    categoryId?: string;
    keyword?: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    const queryParams: any = {
      storeIds: params.storeIds.join(','),
      page: params.page ?? 0,
      size: params.size ?? 10,
    };
    if (params.categoryId) queryParams.categoryId = params.categoryId;
    if (params.keyword) queryParams.keyword = params.keyword;
    return this.apiService.get<any>('/api/v1/inventory-management/matrix', queryParams);
  }

  /**
   * Lấy danh sách cảnh báo tồn kho tối thiểu
   */
  public getLowStock(params: {
    storeId?: string;
    threshold?: number;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/inventory-management/low-stock', params);
  }

  /**
   * Tra cứu phiếu điều chuyển giữa các cửa hàng
   */
  public getTransfers(params: {
    fromStoreId?: string;
    toStoreId?: string;
    status?: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/stock-management/transfers', params);
  }

  /**
   * Tra cứu bảng tổng hợp chứng từ kho hợp nhất (Receipts, Issues, Transfers)
   */
  public getUnifiedDocuments(params: {
    storeId?: string;
    type?: StockDocumentType;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/stock-management/documents', params);
  }

  /**
   * Lấy chi tiết chứng từ kho đã hydrat hóa sản phẩm
   */
  public getDocumentDetails(documentType: StockDocumentType, id: string): Observable<any> {
    return this.apiService.get<any>(`/api/v1/stock-management/documents/${documentType}/${id}`);
  }

  /**
   * Kiểm toán và đối soát tồn kho cửa hàng giữa số dư tức thời và sổ cái biến động (Backend SSOT)
   * Endpoint: GET /api/v1/inventory/reconciliation?storeId={storeId}&page={page}&size={size}
   */
  public getReconciliation(params: {
    storeId: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/inventory/reconciliation', params);
  }

  /**
   * Đối soát cân bằng toán học giữa Tổng tồn Lô và Tồn kho tổng (Backend SSOT)
   * Endpoint: GET /api/v1/inventory/lots/reconciliation?storeId={storeId}
   */
  public getLotReconciliation(storeId: string): Observable<any> {
    return this.apiService.get<any>('/api/v1/inventory/lots/reconciliation', { storeId });
  }

  /**
   * Báo cáo cảnh báo danh sách lô sắp hết hạn (Backend SSOT)
   * Endpoint: GET /api/v1/inventory/lots/expiry-report?storeId={storeId}&days={days}
   */
  public getExpiryReport(storeId: string, days?: number): Observable<any> {
    return this.apiService.get<any>('/api/v1/inventory/lots/expiry-report', {
      storeId,
      days: days ?? 30,
    });
  }

  // Phiếu xuất kho (backend StockIssueController, quyền STOCK_ISSUE_MANAGEMENT)
  createStockIssue(payload: StockIssueRequest) {
    return this.apiService.post<{ data: StockIssueResponse }>('/api/v1/catalog/stock-issues', payload).pipe(timeout(20000), map(res => res.data));
  }
  postStockIssue(id: string) {
    return this.apiService.post<{ data: StockIssueResponse }>(`/api/v1/catalog/stock-issues/${encodeURIComponent(id)}/post`, {}).pipe(timeout(20000), map(res => res.data));
  }
  cancelStockIssue(id: string) {
    return this.apiService.post<{ data: StockIssueResponse }>(`/api/v1/catalog/stock-issues/${encodeURIComponent(id)}/cancel`, {}).pipe(timeout(20000), map(res => res.data));
  }
  getStockIssues(params: { storeId?: string; page?: number; size?: number }): Observable<any> {
    return this.apiService.get<any>('/api/v1/catalog/stock-issues', params).pipe(timeout(20000), map(res => res?.data ?? res));
  }

  // Phiếu kiểm kê (backend StockTakeController, quyền STOCKTAKE_MANAGEMENT)
  createStockTake(payload: StockTakeRequest) {
    return this.apiService.post<{ data: StockTakeResponse }>('/api/v1/catalog/stock-takes', payload).pipe(timeout(20000), map(res => res.data));
  }
  postStockTake(id: string) {
    return this.apiService.post<{ data: StockTakeResponse }>(`/api/v1/catalog/stock-takes/${encodeURIComponent(id)}/post`, {}).pipe(timeout(20000), map(res => res.data));
  }
  cancelStockTake(id: string) {
    return this.apiService.post<{ data: StockTakeResponse }>(`/api/v1/catalog/stock-takes/${encodeURIComponent(id)}/cancel`, {}).pipe(timeout(20000), map(res => res.data));
  }
  getStockTakes(params: { storeId?: string; page?: number; size?: number }): Observable<any> {
    return this.apiService.get<any>('/api/v1/catalog/stock-takes', params).pipe(timeout(20000), map(res => res?.data ?? res));
  }

  // Danh sách lô theo cửa hàng + sản phẩm (backend StockLotController, quyền INVENTORY_LOT_MANAGEMENT; cả 2 param bắt buộc)
  getStockLots(storeId: string, merchantProductId: string) {
    return this.apiService.get<{ data: StockLotItem[] }>('/api/v1/inventory/lots', { storeId, merchantProductId }).pipe(timeout(20000), map(res => res.data ?? []));
  }

  // Thứ tự ưu tiên xuất lô thủ công (chỉ các bản active, rank tăng dần).
  getLotPriorities(storeId: string, merchantProductId: string) {
    return this.apiService.get<{ data: StoreLotPriorityItem[] }>('/api/v1/inventory/lots/priorities', { storeId, merchantProductId })
      .pipe(timeout(20000), map(res => res.data ?? []));
  }
  // Upsert một lô: isActive=false để gỡ khỏi thứ tự thủ công (không xóa lịch sử).
  setLotPriority(payload: {
    storeId: string; merchantProductId: string; lotId: string;
    priorityRank: number; isActive: boolean; reason?: string
  }) {
    return this.apiService.post<{ data: StoreLotPriorityItem }>('/api/v1/inventory/lots/priorities', payload)
      .pipe(timeout(20000), map(res => res.data));
  }
  // Mô phỏng phân bổ theo thứ tự ưu tiên thủ công + policy; không trừ kho.
  // Tuyệt đối không dùng /allocate-smart (server khóa, trả 422).
  previewLotAllocation(payload: {
    storeId: string; merchantProductId: string;
    requestedQty: number; policy: 'FEFO' | 'FIFO'
  }) {
    return this.apiService.post<{ data: LotAllocationPreviewResult }>('/api/v1/inventory/lots/preview-allocation', payload)
      .pipe(timeout(20000), map(res => res.data));
  }
  // Chốt sổ cuối ngày: tạo/lấy bản nháp theo ngày, ghi sổ chính thức khi xác nhận
  createOrGetDailyClose(payload: StockDailyCloseRequest) {
    return this.apiService.post<{ data: StockDailyCloseResponse }>('/api/v1/catalog/stock-daily-closes', payload).pipe(timeout(20000), map(res => res.data));
  }
  postDailyClose(id: string) {
    return this.apiService.post<{ data: StockDailyCloseResponse }>(`/api/v1/catalog/stock-daily-closes/${encodeURIComponent(id)}/post`, {}).pipe(timeout(20000), map(res => res.data));
  }
  getDailyClose(id: string) {
    return this.apiService.get<{ data: StockDailyCloseResponse }>(`/api/v1/catalog/stock-daily-closes/${encodeURIComponent(id)}`).pipe(timeout(20000), map(res => res.data));
  }
}
