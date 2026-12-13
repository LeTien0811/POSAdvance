import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { CommonModule, DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { TagModule } from 'primeng/tag';
import {
  InventoryReconciliationDto,
  LotReconciliationResponse,
  ReconciliationStatus,
} from '../../../../../../../../shared/interfaces/inventory-management.interface';
import {
  getReconciliationStatusLabel,
  getReconciliationStatusSeverity,
} from '../../utils/inventory-status.util';

@Component({
  selector: 'app-inventory-reconciliation-table',
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, TagModule, DecimalPipe, DatePipe],
  template: `
    <div class="space-y-3 flex-1 min-h-0 flex flex-col w-full">
      <!-- 1. Prominent Audit & Mismatch Alert Banner -->
      @if (!isLoading()) {
        @if (hasMismatches() || (lotReconciliation() && !lotReconciliation()?.allMatched)) {
          <div
            class="p-3 bg-red-50 border border-red-300 rounded-lg text-red-800 text-xs space-y-1.5 shadow-2xs"
            role="alert"
          >
            <div class="font-bold flex items-center gap-2 text-sm text-red-700">
              <i class="pi pi-exclamation-triangle text-red-600 text-base"></i>
              PHÁT HIỆN SAI LỆCH ĐỐI SOÁT TỒN KHO (INVENTORY MISMATCH DETECTED)
            </div>
            <p class="text-[11px] leading-relaxed text-red-700">
              Hệ thống phát hiện sai lệch giữa số dư tức thời và sổ cái biến động kho
              (<code>inventory_movements</code>) hoặc chênh lệch giữa tồn kho tổng và tổng tồn các lô hàng
              (<code>lot_balances</code>). Vui lòng kiểm tra các bản ghi đánh dấu đỏ bên dưới để đối chiếu chứng từ gốc.
            </p>
            <div class="flex flex-wrap gap-4 pt-1 text-[11px] font-medium text-red-800">
              <span>Số dòng sai lệch: <b>{{ mismatchedCount() }}</b> sản phẩm</span>
              @if (lotReconciliation()) {
                <span>
                  Trạng thái đối soát Lô:
                  <b class="text-red-700">{{ lotReconciliation()?.allMatched ? 'Khớp lô' : 'Lệch tổng Lô vs Kho' }}</b>
                </span>
              }
            </div>
          </div>
        } @else if (rows().length > 0 && isAllVerifiedMatched()) {
          <div
            class="p-3 bg-emerald-50 border border-emerald-200 rounded-lg text-emerald-800 text-xs flex items-center justify-between shadow-2xs"
          >
            <div class="flex items-center gap-2">
              <i class="pi pi-check-circle text-emerald-600 text-base"></i>
              <span>
                <b>Đối soát hoàn tất & toàn vẹn:</b> Tất cả <b>{{ totalRecords() }}</b> sản phẩm đã kiểm toán đều
                khớp 100% giữa số dư kho tức thời, sổ cái biến động và tổng số dư các lô hàng.
              </span>
            </div>
            <span class="text-[11px] font-mono text-emerald-700">Audit Status: 100% MATCHED</span>
          </div>
        }
      }

      <!-- 2. Audit Control & Filter Strip -->
      <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs px-1 shrink-0 bg-white p-2.5 rounded-lg border border-[var(--color-greyScale-100)]">
        <!-- Status Filter Buttons -->
        <div class="flex items-center gap-1.5">
          <span class="text-[var(--color-greyScale-500)] font-medium mr-1">Bộ lọc kiểm toán:</span>
          <button
            type="button"
            (click)="activeStatusFilter.set('ALL')"
            [class.bg-[var(--color-primary-300)]]="activeStatusFilter() === 'ALL'"
            [class.text-white]="activeStatusFilter() === 'ALL'"
            [class.bg-[var(--color-greyScale-100)]]="activeStatusFilter() !== 'ALL'"
            [class.text-[var(--color-greyScale-700)]]="activeStatusFilter() !== 'ALL'"
            class="px-2.5 py-1 rounded text-xs font-semibold cursor-pointer transition"
          >
            Tất cả ({{ rows().length }})
          </button>
          <button
            type="button"
            (click)="activeStatusFilter.set('MISMATCHED')"
            [class.bg-red-600]="activeStatusFilter() === 'MISMATCHED'"
            [class.text-white]="activeStatusFilter() === 'MISMATCHED'"
            [class.bg-red-50]="activeStatusFilter() !== 'MISMATCHED'"
            [class.text-red-700]="activeStatusFilter() !== 'MISMATCHED'"
            class="px-2.5 py-1 rounded text-xs font-semibold cursor-pointer transition border border-red-200"
          >
            Sai lệch ({{ mismatchedCount() }})
          </button>
          <button
            type="button"
            (click)="activeStatusFilter.set('MATCHED')"
            [class.bg-emerald-600]="activeStatusFilter() === 'MATCHED'"
            [class.text-white]="activeStatusFilter() === 'MATCHED'"
            [class.bg-emerald-50]="activeStatusFilter() !== 'MATCHED'"
            [class.text-emerald-700]="activeStatusFilter() !== 'MATCHED'"
            class="px-2.5 py-1 rounded text-xs font-semibold cursor-pointer transition border border-emerald-200"
          >
            Khớp hoàn toàn ({{ matchedCount() }})
          </button>
        </div>

        <!-- Audit Metadata & Source -->
        <div class="flex items-center gap-3 text-[11px] text-[var(--color-greyScale-500)]">
          <span>Nguồn: <b>inventory_movements</b> & <b>lot_balances</b></span>
          @if (auditTimestamp()) {
            <span>Thời gian: <b class="font-mono">{{ auditTimestamp() | date: 'HH:mm:ss dd/MM/yyyy' }}</b></span>
          }
          <span class="px-2 py-0.5 rounded bg-amber-50 text-amber-800 border border-amber-200 font-medium">
            Chỉ đọc (Read-only Audit)
          </span>
        </div>
      </div>

      <!-- 3. Table Container -->
      <div class="flex-1 min-h-0 relative flex flex-col w-full">
        <p-table
          [value]="filteredRows()"
          [lazy]="true"
          (onLazyLoad)="lazyLoad.emit($event)"
          [paginator]="true"
          [rows]="pageSize()"
          [totalRecords]="totalRecords()"
          [rowsPerPageOptions]="[10, 20, 50]"
          [loading]="isLoading()"
          [scrollable]="true"
          scrollHeight="flex"
          responsiveLayout="scroll"
          [rowHover]="true"
          [tableStyle]="{ 'min-width': '72rem' }"
          styleClass="p-datatable-sm w-full bg-white text-[var(--color-greyScale-800)] finpos-table-fill rounded-lg border border-[var(--color-greyScale-100)]"
        >
          <ng-template pTemplate="header">
            <tr class="bg-[var(--color-greyScale-25)] border-b border-[var(--color-greyScale-100)] text-xs text-[var(--color-greyScale-600)] font-semibold uppercase tracking-wider text-left">
              <th class="p-3 whitespace-nowrap">Sản phẩm & SKU</th>
              <th class="p-3 text-center whitespace-nowrap">ĐVT</th>
              <th class="p-3 text-right whitespace-nowrap">Tồn tức thời</th>
              <th class="p-3 text-right whitespace-nowrap">Tồn Sổ cái</th>
              <th class="p-3 text-right whitespace-nowrap">Chênh lệch</th>
              <th class="p-3 text-right whitespace-nowrap">Tổng tồn Lô</th>
              <th class="p-3 text-center whitespace-nowrap">Số biến động</th>
              <th class="p-3 text-center whitespace-nowrap">Đầu kỳ</th>
              <th class="p-3 text-center whitespace-nowrap">Trạng thái đối soát</th>
              <th class="p-3 text-left whitespace-nowrap">Chi tiết kiểm toán / Ghi chú</th>
            </tr>
          </ng-template>

          <ng-template pTemplate="body" let-row>
            <tr
              class="border-b border-[var(--color-greyScale-100)] text-xs hover:bg-[var(--color-greyScale-25)]"
              [class.bg-red-50]="row.status === 'MISMATCHED'"
            >
              <td class="p-3">
                <div class="font-semibold text-[var(--color-greyScale-900)]">{{ row.productName }}</div>
                <div class="font-mono text-[10px] text-[var(--color-greyScale-500)]">{{ row.sku || '-' }}</div>
              </td>
              <td class="p-3 text-center text-[var(--color-greyScale-600)]">{{ row.unitCode || '-' }}</td>
              <td class="p-3 text-right font-mono font-bold text-[var(--color-greyScale-900)]">
                {{ row.currentOnHandQty | number: '1.0-2' }}
              </td>
              <td class="p-3 text-right font-mono font-bold text-[var(--color-primary-300)]">
                {{ row.calculatedOnHandQty | number: '1.0-2' }}
              </td>
              <td
                class="p-3 text-right font-mono font-bold"
                [ngClass]="row.difference === 0 ? 'text-emerald-700' : 'text-rose-600'"
              >
                {{ row.difference | number: '1.0-2' }}
              </td>
              <td class="p-3 text-right font-mono font-medium text-[var(--color-greyScale-800)]">
                {{ getLotTotalForProduct(row.productId) !== null ? (getLotTotalForProduct(row.productId) | number: '1.0-2') : '-' }}
              </td>
              <td class="p-3 text-center font-mono text-[11px]">{{ row.movementCount }}</td>
              <td class="p-3 text-center">
                <span
                  class="px-2 py-0.5 rounded text-[10px] font-semibold"
                  [ngClass]="row.hasOpeningBalance ? 'bg-emerald-50 text-emerald-700 border border-emerald-200' : 'bg-amber-50 text-amber-700 border border-amber-200'"
                >
                  {{ row.hasOpeningBalance ? 'Có đầu kỳ' : 'Chưa có' }}
                </span>
              </td>
              <td class="p-3 text-center">
                <p-tag
                  [value]="getStatusLabel(row.status)"
                  [severity]="getStatusSeverity(row.status)"
                ></p-tag>
              </td>
              <td class="p-3 text-[11px] text-[var(--color-greyScale-600)] max-w-xs truncate">
                {{ row.details || row.note || '-' }}
              </td>
            </tr>
          </ng-template>

          <ng-template pTemplate="emptymessage">
            <tr>
              <td colspan="10" class="p-8 text-center text-[var(--color-greyScale-400)] text-xs">
                <i class="pi pi-check-circle text-2xl mb-2 block text-[var(--color-greyScale-300)]"></i>
                <span>Không tìm thấy bản ghi đối soát nào cho tiêu chí đã chọn.</span>
              </td>
            </tr>
          </ng-template>
        </p-table>
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryReconciliationTableComponent {
  // Inputs
  readonly rows = input<InventoryReconciliationDto[]>([]);
  readonly lotReconciliation = input<LotReconciliationResponse | null>(null);
  readonly totalRecords = input<number>(0);
  readonly pageSize = input<number>(10);
  readonly isLoading = input<boolean>(false);
  readonly selectedStoreName = input<string>('');

  // Outputs
  readonly lazyLoad = output<any>();

  // Filter state
  readonly activeStatusFilter = signal<'ALL' | 'MATCHED' | 'MISMATCHED'>('ALL');

  // Status helpers
  readonly getStatusLabel = getReconciliationStatusLabel;
  readonly getStatusSeverity = getReconciliationStatusSeverity;

  // Filtered rows
  readonly filteredRows = computed(() => {
    const list = this.rows();
    const filter = this.activeStatusFilter();
    if (filter === 'MATCHED') {
      return list.filter((r) => r.status === 'MATCHED');
    }
    if (filter === 'MISMATCHED') {
      return list.filter((r) => r.status === 'MISMATCHED' || r.difference !== 0);
    }
    return list;
  });

  // Mismatch calculation
  readonly mismatchedCount = computed(() => {
    return this.rows().filter((r) => r.status === 'MISMATCHED' || r.difference !== 0).length;
  });

  readonly matchedCount = computed(() => {
    return this.rows().filter((r) => r.status === 'MATCHED' && r.difference === 0).length;
  });

  readonly hasMismatches = computed(() => {
    return this.mismatchedCount() > 0;
  });

  /**
   * Chỉ coi là đối soát toàn vẹn thành công khi:
   * 1. Có ít nhất một bản ghi đối soát được kiểm tra.
   * 2. 100% bản ghi đều có status === 'MATCHED' và difference === 0.
   * 3. lotReconciliation (nếu có) cũng phải có allMatched === true.
   * TUYỆT ĐỐI KHÔNG coi là thành công chỉ vì HTTP 200!
   */
  readonly isAllVerifiedMatched = computed(() => {
    const list = this.rows();
    if (list.length === 0) return false;
    const allRowsMatched = list.every((r) => r.status === 'MATCHED' && r.difference === 0);
    const lotAudit = this.lotReconciliation();
    if (lotAudit && !lotAudit.allMatched) {
      return false;
    }
    return allRowsMatched;
  });

  // Timestamp of audit from first row or current time
  readonly auditTimestamp = computed(() => {
    const firstRow = this.rows()[0];
    return firstRow?.reconciledAt || null;
  });

  /**
   * Lấy tổng tồn lô tương ứng với sản phẩm từ lotReconciliation
   */
  getLotTotalForProduct(productId: string): number | null {
    const lotAudit = this.lotReconciliation();
    if (!lotAudit || !lotAudit.items) return null;
    const item = lotAudit.items.find((i) => i.merchantProductId === productId);
    return item ? item.sumLotBalanceOnHand : null;
  }
}
