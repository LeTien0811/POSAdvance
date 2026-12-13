import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { CommonModule, CurrencyPipe, DecimalPipe } from '@angular/common';
import { TableModule } from 'primeng/table';
import { TagModule } from 'primeng/tag';
import { InventoryRowDto } from '../../../../../../../../shared/interfaces/inventory-management.interface';
import {
  getStockStatusLabel,
  getStockStatusSeverity,
} from '../../utils/inventory-status.util';

@Component({
  selector: 'app-inventory-balance-table',
  standalone: true,
  imports: [CommonModule, TableModule, TagModule, CurrencyPipe, DecimalPipe],
  template: `
    <!-- Summary Header Strip -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs px-1 shrink-0">
      <div class="text-greyScale-600">
        Tổng cộng: <b class="text-greyScale-900 font-semibold">{{ totalRecords() }}</b> sản phẩm tồn kho
      </div>
      <div class="flex items-center gap-3 text-xs">
        <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-emerald-500"></span> Còn hàng</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-amber-500"></span> Sắp hết</span>
        <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-rose-500"></span> Hết hàng</span>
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
        [tableStyle]="{ 'min-width': '62rem' }"
        styleClass="p-datatable-sm w-full bg-white text-greyScale-800 finpos-table-fill"
      >
        <ng-template pTemplate="header">
          <tr class="bg-greyScale-25 border-b border-greyScale-100 text-xs text-greyScale-600 font-semibold uppercase tracking-wider text-left">
            <th class="p-3.5 whitespace-nowrap">Sản phẩm</th>
            <th class="p-3.5 whitespace-nowrap">SKU</th>
            <th class="p-3.5 whitespace-nowrap">ĐVT</th>
            <th class="p-3.5 whitespace-nowrap">Danh mục</th>
            <th class="p-3.5 text-center whitespace-nowrap">Phạm vi</th>
            <th class="p-3.5 text-right whitespace-nowrap">Tồn thực tế</th>
            <th class="p-3.5 text-right whitespace-nowrap">Khả dụng</th>
            @if (view() === 'STORE') {
              <th class="p-3.5 text-right whitespace-nowrap">Giá vốn BQ</th>
            }
            <th class="p-3.5 text-center whitespace-nowrap">Trạng thái</th>
          </tr>
        </ng-template>

        <ng-template pTemplate="body" let-row>
          <tr class="border-b border-greyScale-100 text-sm text-greyScale-700 hover:bg-greyScale-50">
            <td class="p-3.5 font-semibold text-greyScale-900">{{ row.productName }}</td>
            <td class="p-3.5 font-mono text-xs text-greyScale-600">{{ row.sku || '-' }}</td>
            <td class="p-3.5 text-greyScale-600">{{ row.unitCode }}</td>
            <td class="p-3.5 text-greyScale-600">{{ row.categoryName || '-' }}</td>
            <td class="p-3.5 text-center">
              <span
                class="px-2 py-0.5 rounded text-[10px] font-semibold"
                [ngClass]="row.scope === 'STORE_SPECIFIC' ? 'bg-amber-50 text-amber-700' : 'bg-blue-50 text-blue-700'"
              >
                {{ row.scope === 'STORE_SPECIFIC' ? 'Riêng Store' : 'Toàn chuỗi' }}
              </span>
            </td>
            <td class="p-3.5 text-right font-mono font-bold text-greyScale-900">
              {{ row.onHandQuantity | number: '1.0-2' }}
            </td>
            <td class="p-3.5 text-right font-mono font-bold" [ngClass]="row.availableQuantity > 0 ? 'text-emerald-700' : 'text-rose-600'">
              {{ row.availableQuantity | number: '1.0-2' }}
            </td>
            @if (view() === 'STORE') {
              <td class="p-3.5 text-right font-mono text-greyScale-700">
                {{ row.averageUnitCost != null ? (row.averageUnitCost | currency: 'VND' : 'symbol' : '1.0-0') : '-' }}
              </td>
            }
            <td class="p-3.5 text-center">
              <p-tag
                [value]="getStatusLabel(row.stockStatus)"
                [severity]="getStatusSeverity(row.stockStatus)"
              ></p-tag>
            </td>
          </tr>
        </ng-template>

        <ng-template pTemplate="emptymessage">
          <tr>
            <td [attr.colspan]="view() === 'STORE' ? 9 : 8" class="p-8 text-center text-greyScale-400">
              <i class="pi pi-box text-3xl mb-2 block text-greyScale-300"></i>
              <span>Không tìm thấy dữ liệu tồn kho nào.</span>
            </td>
          </tr>
        </ng-template>
      </p-table>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryBalanceTableComponent {
  rows = input<InventoryRowDto[]>([]);
  totalRecords = input<number>(0);
  pageSize = input<number>(10);
  isLoading = input<boolean>(false);
  view = input<'MERCHANT' | 'STORE'>('MERCHANT');

  lazyLoad = output<any>();

  getStatusLabel = getStockStatusLabel;
  getStatusSeverity = getStockStatusSeverity;
}

