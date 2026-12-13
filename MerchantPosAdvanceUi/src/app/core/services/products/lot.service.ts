import { inject, Injectable, signal } from '@angular/core';
import { Observable, of } from 'rxjs';
import { finalize, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { PageQuery, PageResult } from '../../models/pagination.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';
import {
  LotAllocationPreview,
  LotPriorityUpdateRequest,
  LotStatus,
  LotStatusChangeRequest,
  PickingPolicy,
  StockLot,
  StoreLotPriority,
} from '../../../shared/interfaces/lot-management.interface';

@Injectable({
  providedIn: 'root',
})
export class LotService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly lotsUrl = '/api/v1/inventory/lots';
  private readonly prioritiesUrl = '/api/v1/inventory/lots/priorities';

  private readonly _lots = signal<StockLot[]>([]);
  private readonly _priorities = signal<StoreLotPriority[]>([]);
  private readonly _isLoading = signal<boolean>(false);

  public readonly lots = this._lots.asReadonly();
  public readonly priorities = this._priorities.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Lấy danh sách lô hàng theo sản phẩm và cửa hàng (GET /api/v1/inventory/lots)
   * Tham số Backend SSOT: storeId, merchantProductId
   */
  public getLots(params: {
    productId?: string;
    merchantProductId?: string;
    storeId?: string;
    status?: LotStatus;
    keyword?: string;
    page?: number;
    size?: number;
  }): Observable<PageResult<StockLot>> {
    this._isLoading.set(true);
    const queryParams: Record<string, string | number> = {
      page: params.page ?? 0,
      size: params.size ?? 10,
    };

    const targetProductId = params.merchantProductId || params.productId || '';
    if (targetProductId) {
      queryParams['merchantProductId'] = targetProductId;
    }
    if (params.storeId) {
      queryParams['storeId'] = params.storeId;
    }
    if (params.status) queryParams['status'] = params.status;
    if (params.keyword) queryParams['keyword'] = params.keyword.trim();

    return this.apiService.get<any>(this.lotsUrl, queryParams).pipe(
      map((res) => {
        // Hỗ trợ cả ApiResponse<List<StockLotResponse>> từ backend SSOT lẫn cấu trúc PageResult
        const rawItems = Array.isArray(res)
          ? res
          : res && res.data && Array.isArray(res.data)
          ? res.data
          : res && res.items && Array.isArray(res.items)
          ? res.items
          : [];

        const items: StockLot[] = rawItems.map((item: any) => ({
          id: item.lotId || item.id,
          lotNumber: item.lotCode || item.lotNumber || `LOT-${item.id}`,
          productId: item.merchantProductId || item.productId || targetProductId,
          productName: item.productName || 'Sản phẩm',
          sku: item.sku || '',
          storeId: item.storeId || params.storeId || '',
          onHandQty: item.onHandQty ?? item.initialQty ?? 0,
          availableQty: item.availableQty ?? (item.onHandQty ? item.onHandQty - (item.reservedQty ?? 0) : item.initialQty ?? 0),
          reservedQty: item.reservedQty ?? 0,
          expiryDate: item.expiryAt || item.expiryDate || '',
          mfgDate: item.manufacturedAt || item.mfgDate || '',
          status: item.status || 'ACTIVE',
          unitCost: item.unitCost ?? 0,
          supplierName: item.supplierName,
          createdAt: item.createdAt || new Date().toISOString(),
          updatedAt: item.updatedAt || new Date().toISOString(),
        }));

        const pageResult: PageResult<StockLot> = {
          items,
          totalElements: items.length,
          page: params.page ?? 0,
          size: params.size ?? 10,
          totalPages: 1,
        };

        this._lots.set(pageResult.items);
        return pageResult;
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Cập nhật trạng thái lô hàng (PATCH /api/v1/inventory/lots/{lotId}/status?status=...)
   * Backend SSOT: Nhận @RequestParam String status
   */
  public updateLotStatus(request: LotStatusChangeRequest): Observable<StockLot> {
    this._isLoading.set(true);
    const url = `${this.lotsUrl}/${encodeURIComponent(request.lotId)}/status?status=${encodeURIComponent(request.newStatus)}`;
    return this.apiService.patch<any>(url, {}).pipe(
      map((res) => {
        const data = res && res.data ? res.data : res;
        return {
          id: data.lotId || request.lotId,
          lotNumber: data.lotCode || request.lotId,
          productId: data.merchantProductId || '',
          productName: 'Sản phẩm',
          sku: '',
          storeId: data.storeId || '',
          onHandQty: data.onHandQty ?? 0,
          availableQty: data.availableQty ?? 0,
          reservedQty: data.reservedQty ?? 0,
          expiryDate: data.expiryAt || '',
          mfgDate: data.manufacturedAt || '',
          status: data.status || request.newStatus,
          unitCost: data.unitCost ?? 0,
          supplierName: data.supplierName,
          createdAt: new Date().toISOString(),
          updatedAt: new Date().toISOString(),
        } as StockLot;
      }),
      tap((updated) => {
        this._lots.update((list) =>
          list.map((item) => (item.id === updated.id ? { ...item, ...updated } : item)),
        );
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Lấy danh sách cấu hình thứ tự ưu tiên xuất lô của cửa hàng
   * GET /api/v1/inventory/lots/priorities?storeId=...&merchantProductId=...
   */
  public getLotPriorities(params: {
    storeId: string;
    productId?: string;
    merchantProductId?: string;
  }): Observable<StoreLotPriority[]> {
    this._isLoading.set(true);
    const queryParams: Record<string, string> = { storeId: params.storeId };
    const prodId = params.merchantProductId || params.productId;
    if (prodId) queryParams['merchantProductId'] = prodId;

    return this.apiService.get<any>(this.prioritiesUrl, queryParams).pipe(
      map((res) => {
        const rawList = Array.isArray(res)
          ? res
          : res && res.data && Array.isArray(res.data)
          ? res.data
          : [];
        return rawList.map((item: any) => ({
          id: item.priorityId || item.id,
          storeId: item.storeId || params.storeId,
          productId: item.merchantProductId || prodId || '',
          lotId: item.lotId,
          lotNumber: item.lotCode || `LOT-${item.lotId}`,
          rank: item.priorityRank ?? 1,
          pickingPolicy: 'FEFO',
          status: item.isActive === false ? 'INACTIVE' : 'ACTIVE',
        } as StoreLotPriority));
      }),
      tap((data) => this._priorities.set(data || [])),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Cập nhật thứ tự ưu tiên xuất lô của cửa hàng (POST /api/v1/inventory/lots/priorities)
   * Body chuẩn Backend SSOT: StoreLotPriorityRequest { storeId, lotId, priorityRank, isActive }
   */
  public updateLotPriority(request: {
    storeId: string;
    lotId: string;
    priorityRank: number;
    isActive?: boolean;
    productId?: string;
    lotNumber?: string;
  }): Observable<StoreLotPriority> {
    this._isLoading.set(true);
    const payload = {
      storeId: request.storeId,
      lotId: request.lotId,
      priorityRank: request.priorityRank,
      isActive: request.isActive ?? true,
    };
    return this.apiService.post<any>(this.prioritiesUrl, payload).pipe(
      map((res) => {
        const data = res && res.data ? res.data : res;
        return {
          id: data.priorityId || data.id || `prio-${request.lotId}`,
          storeId: data.storeId || request.storeId,
          productId: data.merchantProductId || request.productId || '',
          lotId: data.lotId || request.lotId,
          lotNumber: data.lotCode || request.lotNumber || `LOT-${request.lotId}`,
          rank: data.priorityRank ?? request.priorityRank,
          pickingPolicy: 'FEFO',
          status: (data.isActive ?? request.isActive ?? true) ? 'ACTIVE' : 'INACTIVE',
        } as StoreLotPriority;
      }),
      tap((updated) => {
        this._priorities.update((list) =>
          list.map((item) => (item.lotId === updated.lotId ? { ...item, ...updated } : item)),
        );
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Sắp xếp danh sách lô hàng theo chính sách xuất kho:
   * - FEFO (First Expired, First Out): Hạn dùng gần nhất xuất trước.
   * - FIFO (First In, First Out): Ngày sản xuất / ngày tạo cũ nhất xuất trước.
   */
  public sortLotsByPolicy(lots: StockLot[], policy: PickingPolicy): StockLot[] {
    const activeLots = [...lots].filter(
      (lot) => lot.status === 'ACTIVE' && lot.availableQty > 0,
    );

    if (policy === 'FEFO') {
      return activeLots.sort((a, b) => {
        // Lô có hạn sử dụng xếp trước, hạn gần nhất lên đầu
        if (!a.expiryDate && !b.expiryDate) return 0;
        if (!a.expiryDate) return 1;
        if (!b.expiryDate) return -1;
        return new Date(a.expiryDate).getTime() - new Date(b.expiryDate).getTime();
      });
    } else {
      // FIFO: Ngày sản xuất hoặc ngày tạo cũ nhất lên đầu
      return activeLots.sort((a, b) => {
        const timeA = a.mfgDate ? new Date(a.mfgDate).getTime() : (a.createdAt ? new Date(a.createdAt).getTime() : 0);
        const timeB = b.mfgDate ? new Date(b.mfgDate).getTime() : (b.createdAt ? new Date(b.createdAt).getTime() : 0);
        return timeA - timeB;
      });
    }
  }

  /**
   * Mô phỏng phân bổ lô tự động (Picking Allocation Simulation)
   * Thu ngân bán lẻ POS KHÔNG cần chọn lô; backend hoặc chính sách quản lý sẽ tự phân bổ.
   */
  public previewAllocation(params: {
    productId: string;
    storeId: string;
    requestedQty: number;
    pickingPolicy?: PickingPolicy;
    availableLots?: StockLot[];
  }): Observable<LotAllocationPreview> {
    const policy = params.pickingPolicy || 'FEFO';
    const reqQty = Math.max(0, params.requestedQty);

    // Nếu truyền danh sách lô có sẵn, tính toán trực tiếp
    if (params.availableLots && params.availableLots.length > 0) {
      const sorted = this.sortLotsByPolicy(params.availableLots, policy);
      let needed = reqQty;
      const allocated: any[] = [];

      for (let i = 0; i < sorted.length && needed > 0; i++) {
        const lot = sorted[i];
        const canTake = Math.min(lot.availableQty, needed);
        if (canTake > 0) {
          allocated.push({
            lotId: lot.id,
            lotNumber: lot.lotNumber,
            allocatedQty: canTake,
            availableQty: lot.availableQty,
            expiryDate: lot.expiryDate,
            mfgDate: lot.mfgDate,
            rank: i + 1,
          });
          needed -= canTake;
        }
      }

      const totalAllocated = reqQty - needed;
      const result: LotAllocationPreview = {
        productId: params.productId,
        storeId: params.storeId,
        requestedQty: reqQty,
        totalAllocatedQty: totalAllocated,
        remainingShortageQty: needed,
        pickingPolicy: policy,
        allocatedLots: allocated,
        isFullyAllocated: needed === 0,
        notes: needed > 0 ? `Thiếu ${needed} sản phẩm trong các lô khả dụng.` : undefined,
      };

      return of(result);
    }

    // Nếu không có danh sách lô sẵn, gọi endpoint Backend SSOT mô phỏng an toàn (POST /api/v1/inventory/lots/preview-allocation)
    // TUYỆT ĐỐI KHÔNG GỌI /allocate-smart vì endpoint đó sẽ trừ kho thật trong CSDL!
    const endpoint = `${this.lotsUrl}/preview-allocation`;
    return this.apiService
      .post<any>(endpoint, {
        storeId: params.storeId,
        merchantProductId: params.productId,
        requestedQty: reqQty,
        policy: policy,
      })
      .pipe(
        map((res) => {
          const data = res && res.data ? res.data : res;
          return {
            productId: data?.merchantProductId || params.productId,
            storeId: data?.storeId || params.storeId,
            requestedQty: data?.requestedQty ?? reqQty,
            totalAllocatedQty: data?.totalAllocatedQty ?? 0,
            remainingShortageQty: data?.shortageQty ?? 0,
            pickingPolicy: data?.pickingPolicy || policy,
            allocatedLots: (data?.allocatedLots || []).map((lot: any, idx: number) => ({
              lotId: lot.lotId,
              lotNumber: lot.lotCode,
              allocatedQty: lot.allocatedQty,
              availableQty: lot.allocatedQty,
              expiryDate: lot.expiryAt,
              rank: idx + 1,
            })),
            isFullyAllocated: data?.isFullyAllocated ?? (data?.shortageQty === 0),
            notes: data?.shortageQty > 0 ? `Thiếu ${data.shortageQty} sản phẩm.` : undefined,
          } as LotAllocationPreview;
        }),
      );
  }
}
