import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { CommonModule, DecimalPipe } from '@angular/common';
import { TableModule } from 'primeng/table';
import { InventoryMatrixRowDto } from '../../../../../../../../shared/interfaces/inventory-management.interface';
import { getStockStatusLabel } from '../../utils/inventory-status.util';

@Component({
  selector: 'app-inventory-matrix-table',
  standalone: true,
  imports: [CommonModule, TableModule, DecimalPipe],
  template: `
    <!-- Summary Header Strip -->
    <div class="flex items-center justify-between text-xs px-1 shrink-0">
      <div class="text-greyScale-600">
        So sánh tồn kho giữa <b class="text-greyScale-900 font-semibold">{{ selectedMatrixStoreIds().length }}</b> cửa hàng được chọn.
      </div>
    </div>

    <!-- Table Container -->
    <div class="flex-1 min-h-0 relative flex flex-col w-full">
      <p-table
        [value]="rows()"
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
        [tableStyle]="{ 'min-width': '64rem' }"
        styleClass="p-datatable-sm w-full bg-white text-greyScale-800 finpos-table-fill"
      >
        <ng-template pTemplate="header">
          <tr class="bg-greyScale-25 border-b border-greyScale-100 text-xs text-greyScale-600 font-semibold uppercase tracking-wider text-left">
            <th class="p-3.5 sticky left-0 bg-greyScale-25 z-10 whitespace-nowrap">Sản phẩm</th>
            <th class="p-3.5 whitespace-nowrap">SKU</th>
            <th class="p-3.5 whitespace-nowrap">ĐVT</th>
            <th class="p-3.5 text-right bg-primary-50 text-primary-800 font-bold whitespace-nowrap">Tổng tồn</th>
            @for (store of stores(); track store.storeId || store.id) {
              @let sid = store.storeId || store.id;
              @if (selectedMatrixStoreIds().includes(sid)) {
                <th class="p-3.5 text-center border-l border-greyScale-200 whitespace-nowrap">
                  {{ store.storeName || store.name }}
                </th>
              }
            }
          </tr>
        </ng-template>

        <ng-template pTemplate="body" let-row>
          <tr class="border-b border-greyScale-100 text-sm text-greyScale-700 hover:bg-greyScale-50">
            <td class="p-3.5 font-semibold text-greyScale-900 sticky left-0 bg-white z-10">{{ row.productName }}</td>
            <td class="p-3.5 font-mono text-xs text-greyScale-600">{{ row.sku || '-' }}</td>
            <td class="p-3.5 text-greyScale-600">{{ row.unitCode }}</td>
            <td class="p-3.5 text-right font-mono font-bold bg-primary-50/50 text-primary-900">
              {{ (row.totalSelectedOnHand != null ? row.totalSelectedOnHand : row.totalOnHand) | number: '1.0-2' }}
            </td>
            @for (store of stores(); track store.storeId || store.id) {
              @let sid = store.storeId || store.id;
              @if (selectedMatrixStoreIds().includes(sid)) {
                @let cell = row.storeStocks ? row.storeStocks[sid] : null;
                <td class="p-3.5 text-center border-l border-greyScale-100">
                  @if (cell) {
                    <div class="font-mono font-bold" [ngClass]="cell.onHandQuantity > 0 ? 'text-greyScale-900' : 'text-rose-500'">
                      {{ cell.onHandQuantity | number: '1.0-2' }}
                    </div>
                    <span
                      class="text-[10px] px-1.5 py-0.5 rounded font-semibold inline-block mt-0.5"
                      [ngClass]="cell.stockStatus === 'IN_STOCK' ? 'bg-emerald-50 text-emerald-700' : cell.stockStatus === 'LOW_STOCK' ? 'bg-amber-50 text-amber-700' : cell.stockStatus === 'OUT_OF_STOCK' || cell.stockStatus === 'NEGATIVE_STOCK' ? 'bg-rose-50 text-rose-700' : cell.stockStatus === 'TRACKED_NO_BALANCE' ? 'bg-blue-50 text-blue-700' : 'bg-greyScale-100 text-greyScale-600'"
                    >
                      {{ getStatusLabel(cell.stockStatus) }}
                    </span>
                  } @else {
                    <span class="text-greyScale-300 font-mono">-</span>
                  }
                </td>
              }
            }
          </tr>
        </ng-template>

        <ng-template pTemplate="emptymessage">
          <tr>
            <td [attr.colspan]="4 + selectedMatrixStoreIds().length" class="p-8 text-center text-greyScale-400">
              <i class="pi pi-th-large text-3xl mb-2 block text-greyScale-300"></i>
              <span>Không có dữ liệu ma trận tồn kho.</span>
            </td>
          </tr>
        </ng-template>
      </p-table>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryMatrixTableComponent {
  rows = input<InventoryMatrixRowDto[]>([]);
  stores = input<any[]>([]);
  selectedMatrixStoreIds = input<string[]>([]);
  totalRecords = input<number>(0);
  pageSize = input<number>(10);
  isLoading = input<boolean>(false);

  lazyLoad = output<any>();

  getStatusLabel = getStockStatusLabel;
}

