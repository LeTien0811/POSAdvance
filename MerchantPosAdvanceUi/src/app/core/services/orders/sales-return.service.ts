import { inject, Injectable, signal } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { finalize, map, switchMap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  PreliminaryInspectionRequest, ReturnEvidenceResponse,
  ApproveRefundRequest,
  CreateReturnCaseRequest,
  DisburseRefundRequest,
  InspectReturnItemRequest,
  RejectRefundRequest,
  ReturnCaseResponse,
  SpringPage,
} from '../../../shared/interfaces/sales-return.interface';
import { OrderResponse } from '../../../shared/interfaces/order.interface';

@Injectable({
  providedIn: 'root',
})
export class SalesReturnService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  // SSOT Backend Endpoint URL
  private readonly returnsUrl = '/api/v1/returns';

  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Tra cứu đơn hàng cần hoàn trả qua mã ID hoặc mã đơn
   */
  public lookupOrder(orderCodeOrId: string, storeId?: string | null): Observable<OrderResponse> {
    this._isLoading.set(true);
    const trimmed = orderCodeOrId.trim();
    const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(trimmed);
    if (!trimmed || (!uuid && !storeId)) {
      this._isLoading.set(false);
      return throwError(() => new Error('Chọn Store và nhập mã Order hoặc UUID.'));
    }
    // Existing authorized Order list + detail APIs, never the unimplemented /orders/lookup alias.
    const request = uuid ? this.apiService.get<OrderResponse>(`/api/v1/orders/${trimmed}`) :
      this.apiService.get<SpringPage<Pick<OrderResponse, 'id' | 'orderCode' | 'storeId'>>>(
        '/api/v1/orders', { storeId, keyword: trimmed, page: 0, size: 100 },
      ).pipe(switchMap(page => {
        const matches = page?.content?.filter(o => o.orderCode === trimmed && o.storeId === storeId);
        if (!page || page.totalElements > 100 || matches?.length !== 1) {
          return throwError(() => new Error('Không xác định duy nhất Order. Vui lòng dùng UUID.'));
        }
        return this.apiService.get<OrderResponse>(`/api/v1/orders/${encodeURIComponent(matches[0].id)}`);
      }));
    return request.pipe(finalize(() => this._isLoading.set(false)));
  }

  /**
   * Tạo yêu cầu trả hàng (POST /api/v1/returns)
   */
  public createReturnCase(request: CreateReturnCaseRequest): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    this.logger.info('SalesReturnService.createReturnCase: Khoi tao ReturnCase', {
      orderId: request.orderId,
      refundRequested: request.refundRequested,
      itemCount: request.items?.length,
    });
    return this.apiService.post<ReturnCaseResponse>(this.returnsUrl, request).pipe(
      map(assertReturnCase),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Lấy danh sách phiếu trả hàng (GET /api/v1/returns)
   * Giữ nguyên Spring Page metadata; không giả phân trang tại client
   */
  public getReturnCases(filter?: {
    storeId?: string; page?: number; size?: number; sort?: string;
  }): Observable<SpringPage<ReturnCaseResponse>> {
    this._isLoading.set(true);
    return this.apiService.get<SpringPage<ReturnCaseResponse>>(this.returnsUrl, filter).pipe(
      map(page => {
        if (!page || !Array.isArray(page.content) || !Number.isSafeInteger(page.totalElements)) {
          throw new Error('Response danh sách trả hàng không đúng Spring Page.');
        }
        page.content.forEach(assertReturnCase);
        return page;
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Lấy chi tiết phiếu trả hàng theo ID (GET /api/v1/returns/{id})
   */
  public getReturnCaseById(id: string): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    return this.apiService.get<ReturnCaseResponse>(`${this.returnsUrl}/${id}`).pipe(
      map(assertReturnCase),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Thẩm định sản phẩm trả và chỉ định kho (POST /api/v1/returns/{returnCaseId}/items/{itemId}/inspect)
   */
  public inspectItem(
    returnCaseId: string,
    itemId: string,
    request: InspectReturnItemRequest,
  ): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    this.logger.info('SalesReturnService.inspectItem: Tham dinh dong hang', {
      returnCaseId,
      itemId,
      condition: request.condition,
      faultType: request.faultType,
      disposition: request.disposition,
    });
    return this.apiService
      .post<ReturnCaseResponse>(`${this.returnsUrl}/${returnCaseId}/items/${itemId}/inspect`, request)
      .pipe(map(assertReturnCase), finalize(() => this._isLoading.set(false)));
  }

  /**
   * Quản lý phê duyệt hoàn tiền (POST /api/v1/returns/{id}/approve-refund)
   */
  public approveRefund(
    id: string,
    payload: ApproveRefundRequest = {},
  ): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    this.logger.info('SalesReturnService.approveRefund: Phe duyet hoan tien', { id, payload });
    return this.apiService
      .post<ReturnCaseResponse>(`${this.returnsUrl}/${id}/approve-refund`, payload)
      .pipe(map(assertReturnCase), finalize(() => this._isLoading.set(false)));
  }

  /**
   * Quản lý từ chối hoàn tiền (POST /api/v1/returns/{id}/reject-refund)
   */
  public rejectRefund(
    id: string,
    payload: RejectRefundRequest,
  ): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    this.logger.warn('SalesReturnService.rejectRefund: Tu choi hoan tien', { id, payload });
    return this.apiService
      .post<ReturnCaseResponse>(`${this.returnsUrl}/${id}/reject-refund`, payload)
      .pipe(map(assertReturnCase), finalize(() => this._isLoading.set(false)));
  }

  /**
   * Chi trả tiền mặt hoàn trả tại quầy (POST /api/v1/returns/{id}/disburse-refund)
   */
  public disburseRefund(
    id: string,
    payload: DisburseRefundRequest,
  ): Observable<ReturnCaseResponse> {
    this._isLoading.set(true);
    this.logger.info('SalesReturnService.disburseRefund: Chi tra tien mat', { id, payload });
    return this.apiService
      .post<ReturnCaseResponse>(`${this.returnsUrl}/${id}/disburse-refund`, payload)
      .pipe(map(assertReturnCase), finalize(() => this._isLoading.set(false)));
  }

  preliminaryInspection(id: string, itemId: string, request: PreliminaryInspectionRequest): Observable<ReturnCaseResponse> {
    return this.apiService.post<ReturnCaseResponse>(`${this.returnsUrl}/${encodeURIComponent(id)}/items/${encodeURIComponent(itemId)}/preliminary-inspection`, request).pipe(map(assertReturnCase));
  }
  uploadEvidence(id: string, itemId: string, file: File): Observable<ReturnEvidenceResponse> {
    if (!['image/png', 'image/jpeg'].includes(file.type) || file.size === 0 || file.size > 5 * 1024 * 1024) {
      return throwError(() => new Error('Chỉ nhận ảnh PNG/JPEG không rỗng, tối đa 5 MiB.'));
    }
    const form = new FormData(); form.append('file', file);
    return this.apiService.post<ReturnEvidenceResponse>(`${this.returnsUrl}/${encodeURIComponent(id)}/evidences?itemId=${encodeURIComponent(itemId)}`, form).pipe(map(e => {
      if (!e?.id || e.returnCaseId !== id || e.returnCaseItemId !== itemId) throw new Error('Chứng cứ trả về không đúng hồ sơ/dòng hàng.');
      return e;
    }));
  }
  evidenceContent(id: string, evidenceId: string): Observable<Blob> {
    return this.apiService.getBlob(`${this.returnsUrl}/${encodeURIComponent(id)}/evidences/${encodeURIComponent(evidenceId)}/content`);
  }

}

/** Raw DTO only. Never interpret an HTTP 200 error envelope as a successful mutation. */
export function assertReturnCase(value: ReturnCaseResponse): ReturnCaseResponse {
  if (!value || typeof value.id !== 'string' || !value.id ||
      typeof value.returnNo !== 'string' || !value.returnNo ||
      typeof value.orderId !== 'string' || !Array.isArray(value.items) ||
      typeof value.returnStatus !== 'string' || typeof value.refundStatus !== 'string') {
    throw new Error('Response trả hàng không hợp lệ; cần tải lại hồ sơ trước khi thao tác tiếp.');
  }
  for (const amount of [value.requestedAmount, value.approvedRefundAmount, value.actualRefundedAmount]) {
    if (typeof amount !== 'number' || !Number.isFinite(amount) || amount < 0 || amount > Number.MAX_SAFE_INTEGER) {
      throw new Error('Số tiền server không hợp lệ; không thể xác nhận kết quả.');
    }
  }
  for (const line of value.items) {
    if (!line.id || !line.orderItemId ||
        [line.requestedQty, line.receivedQty, line.unitPrice, line.unitCost, line.lineTotal].some(
          n => typeof n !== 'number' || !Number.isFinite(n) || n < 0 || n > Number.MAX_SAFE_INTEGER)) {
      throw new Error('Snapshot dòng trả hàng không hợp lệ.');
    }
  }
  return value;
}
