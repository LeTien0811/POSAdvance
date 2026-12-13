import { Injectable, inject, signal } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { Observable, of } from 'rxjs';
import { catchError, delay, tap } from 'rxjs/operators';
import {
  GoodReceiptBar,
  GoodReceiptDoughut,
  GoodReceiptKpi,
  GoodsReceipt,
  GoodsReceiptRequest,
} from '../../../shared/interfaces/good_reciept.interface';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

@Injectable({
  providedIn: 'root',
})
export class ImportReportService {
  private readonly apiService = inject(ApiService);
  private readonly _isLoading = signal<boolean>(false);

  private readonly _goodReciepts = signal<GoodsReceipt[]>([]);
  private readonly _importKpi = signal<GoodReceiptKpi | null>(null);
  private readonly _chartData = signal<{
    bar: GoodReceiptBar;
    doughnut: GoodReceiptDoughut;
  } | null>(null);

  public readonly goodReciepts = this._goodReciepts.asReadonly();
  public readonly importKpi = this._importKpi.asReadonly();
  public readonly chartData = this._chartData.asReadonly();

  getKpi(startDate?: string, endDate?: string): Observable<GoodReceiptKpi> {
    this._isLoading.set(true);
    return this.apiService
      .get<GoodReceiptKpi>('/api/v1/catalog/goods-receipts/kpi', {
        startDate: startDate,
        endDate: endDate,
      })
      .pipe(
        tap({
          next: (res: any) => {
            this._isLoading.set(false);
            this._importKpi.set(res as GoodReceiptKpi);
          },
          error: () => {
            this._importKpi.set(null);
            this._isLoading.set(false);
          },
        }),
      );
  }

  getChartData(
    startDate?: string,
    endDate?: string,
  ): Observable<{ bar: GoodReceiptBar; doughnut: GoodReceiptDoughut }> {
    this._isLoading.set(true);
    return this.apiService
      .get<{ bar: GoodReceiptBar; doughnut: GoodReceiptDoughut }>(
        '/api/v1/catalog/goods-receipts/chart',
        {
          startDate: startDate,
          endDate: endDate,
        },
      )
      .pipe(
        tap({
          next: (res: any) => {
            this._isLoading.set(false);
            this._chartData.set(res);
            console.log('res', res);
          },
          error: () => {
            this._isLoading.set(false);
          },
        }),
      );
  }

  getReports(requestData: GoodsReceiptRequest): Observable<GoodsReceipt[]> {
    this._isLoading.set(true);
    return this.apiService
      .get<any>('/api/v1/catalog/goods-receipts', {
        fromDate: requestData.fromDate,
        toDate: requestData.toDate,
        page: requestData.page,
        size: requestData.size,
      })
      .pipe(
        tap({
          next: (data: any) => {
            const items = PrimeTableAdapter.extractArray<GoodsReceipt>(data);
            this._goodReciepts.set(items);
            this._isLoading.set(false);
          },
          error: () => {
            this._goodReciepts.set([]);
            this._isLoading.set(false);
          },
        }),
        catchError(() => {
          this._goodReciepts.set([]);
          this._isLoading.set(false);
          return of([]);
        }),
      );
  }
}
