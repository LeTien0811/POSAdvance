import { inject, Injectable, signal } from '@angular/core';
import { of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { Inventory, InventoryDTO } from '../../../shared/interfaces/inventory.interface';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

@Injectable({
  providedIn: 'root',
})
export class InventoryService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);
  private readonly _inventory = signal<Inventory[]>([]);
  private readonly _isLoading = signal<boolean>(false);

  public readonly inventory = this._inventory.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();

  public fetchInventoryBatches(page: number = 0, size: number = 10): void {
    this._isLoading.set(true);
    this.apiService
      .get<any>(`/api/v1/catalog/inventory/balances?page=${page}&size=${size}`)
      .pipe(
        catchError((err) => {
          this.logger.error('Lỗi khi fetchInventoryBatches:', err);
          this._inventory.set([]);
          this._isLoading.set(false);
          return of([]);
        }),
      )
      .subscribe({
        next: (data: any) => {
          const items = PrimeTableAdapter.extractArray<Inventory>(data);
          this._inventory.set(items);
          this._isLoading.set(false);
        },
        error: () => {
          this._inventory.set([]);
          this._isLoading.set(false);
        },
      });
  }

  public importBatche(data: InventoryDTO): void {
    this._isLoading.set(true);
    this.apiService.post<any>('/api/v1/catalog/inventory/import', data).subscribe({
      next: (res) => {
        const item = res && typeof res === 'object' && 'data' in res ? res.data : res;
        if (item) {
          this._inventory.update((inv) => {
            const list = Array.isArray(inv) ? inv : [];
            return [...list, item];
          });
        }
        this._isLoading.set(false);
      },
      error: (err) => {
        this.logger.error('Lỗi khi importBatche:', err);
        this._isLoading.set(false);
      },
    });
  }

  /** Chưa có HTTP contract xóa Product (BUG-004): không gọi route bịa, không xóa giả ở UI. */
  public deleteProduct(_id: string): void {
    this.logger.error('BLOCKED_BACKEND_ENDPOINT: Backend chưa công bố contract xóa sản phẩm.');
  }
}
