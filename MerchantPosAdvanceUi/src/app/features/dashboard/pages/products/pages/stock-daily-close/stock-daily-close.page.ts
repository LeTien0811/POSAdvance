import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StockDailyCloseResponse } from '../../../../../../shared/interfaces/inventory-management.interface';

/**
 * Chốt sổ kho cuối ngày: tạo/lấy biên bản nháp theo ngày nghiệp vụ của cửa
 * hàng đang chọn (server duy nhất theo cửa hàng + ngày, gọi lại không tạo
 * trùng), xem tổng hợp rồi ghi sổ chính thức. Quyền INVENTORY_ADJUST do
 * server chặn; UI gate chỉ ẩn thao tác. Đã POSTED thì server từ chối ghi lại.
 */
/** Ngày nghiệp vụ theo giờ địa phương (toISOString UTC lúc 00:30 giờ VN vẫn là hôm trước). */
function localBusinessDate(now = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

@Component({
  selector: 'app-stock-daily-close', standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './stock-daily-close.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block h-full w-full' },
})
export class StockDailyClosePage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(InventoryManagementService);
  readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  readonly canManage = computed(() =>
    this.auth.ready() && this.auth.can('INVENTORY_ADJUST'));

  businessDate = localBusinessDate();
  notes = '';
  readonly close = signal<StockDailyCloseResponse | null>(null);
  readonly loading = signal(false);
  readonly posting = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  private requestSeq = 0;
  private lastStoreId: string | null | undefined = undefined;

  constructor() {
    effect(() => {
      const storeId = this.storeContext.currentStoreId();
      if (this.lastStoreId === undefined) { this.lastStoreId = storeId; return; }
      if (storeId === this.lastStoreId) return;
      this.lastStoreId = storeId;
      this.clearStale();
    });
  }

  private clearStale(): void {
    this.requestSeq++;
    this.close.set(null); this.error.set(null); this.notice.set(null);
    this.loading.set(false); this.posting.set(false);
  }

  onBusinessDateChange(value: string): void {
    if (value === this.businessDate) return;
    this.businessDate = value;
    this.clearStale();
  }

  createOrGet(): void {
    const storeId = this.storeContext.currentStoreId();
    if (!storeId) { this.error.set('Hãy chọn một cửa hàng cụ thể trước khi chốt sổ.'); return; }
    if (!this.businessDate) { this.error.set('Hãy chọn ngày nghiệp vụ.'); return; }
    const seq = ++this.requestSeq;
    this.error.set(null); this.notice.set(null); this.loading.set(true);
    this.api.createOrGetDailyClose({ storeId, businessDate: this.businessDate, notes: this.notes.trim() || undefined })
      .pipe(finalize(() => { if (seq === this.requestSeq) this.loading.set(false); }), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: res => { if (seq !== this.requestSeq) return; this.close.set(res); this.notice.set(res.status === 'POSTED' ? 'Ngày này đã chốt sổ chính thức.' : 'Đã có biên bản nháp, kiểm tra rồi ghi sổ.'); },
        error: () => { if (seq === this.requestSeq) this.error.set('Không tạo được biên bản chốt sổ. Kiểm tra quyền và cửa hàng đang chọn.'); },
      });
  }

  post(): void {
    const current = this.close();
    if (!current || current.status === 'POSTED' || this.posting()) return;
    if (current.storeId !== this.storeContext.currentStoreId() || current.businessDate !== this.businessDate) {
      this.clearStale();
      this.error.set('Biên bản không còn khớp cửa hàng/ngày đang chọn. Hãy tạo/xem lại biên bản.');
      return;
    }
    if (!confirm(`Ghi sổ chốt ngày ${current.businessDate}? Sau khi ghi không sửa được.`)) return;
    const seq = ++this.requestSeq;
    this.error.set(null); this.posting.set(true);
    this.api.postDailyClose(current.id)
      .pipe(finalize(() => { if (seq === this.requestSeq) this.posting.set(false); }), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: res => { if (seq !== this.requestSeq) return; this.close.set(res); this.notice.set('Đã chốt sổ chính thức.'); },
        error: () => { if (seq === this.requestSeq) this.error.set('Ghi sổ thất bại hoặc đã được ghi trước đó. Tải lại biên bản để kiểm tra trạng thái.'); },
      });
  }
}
