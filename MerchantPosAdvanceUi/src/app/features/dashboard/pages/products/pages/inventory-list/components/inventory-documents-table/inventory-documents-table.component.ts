import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { CommonModule, CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { TableModule } from 'primeng/table';
import { TagModule } from 'primeng/tag';
import {
  UnifiedStockDocumentDto,
  StockDocumentType,
} from '../../../../../../../../shared/interfaces/inventory-management.interface';
import { getDocumentStatusSeverity } from '../../utils/inventory-status.util';

@Component({
  selector: 'app-inventory-documents-table',
  standalone: true,
  imports: [CommonModule, TableModule, TagModule, CurrencyPipe, DatePipe, DecimalPipe],
  template: `
    <!-- Summary Header Strip -->
    <div class="flex items-center justify-between text-xs px-1 shrink-0">
      <div class="text-greyScale-600">
        Danh sách chứng từ <b class="font-semibold text-greyScale-800">{{ selectedDocumentType() }}</b>: <b class="text-greyScale-900 font-semibold">{{ totalRecords() }}</b> chứng từ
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
        [tableStyle]="{ 'min-width': '68rem' }"
        styleClass="p-datatable-sm w-full bg-white text-greyScale-800 finpos-table-fill"
      >
        <ng-template pTemplate="header">
          <tr class="bg-greyScale-25 border-b border-greyScale-100 text-xs text-greyScale-600 font-semibold uppercase tracking-wider text-left">
            <th class="p-3.5 whitespace-nowrap">Số chứng từ</th>
            <th class="p-3.5 whitespace-nowrap">Loại</th>
            <th class="p-3.5 whitespace-nowrap">Cửa hàng</th>
            @if (selectedDocumentType() === 'TRANSFER') {
              <th class="p-3.5 whitespace-nowrap">Cửa hàng đích</th>
            }
            <th class="p-3.5 text-right whitespace-nowrap">Tổng dòng</th>
            <th class="p-3.5 text-right whitespace-nowrap">Tổng số lượng</th>
            @if (selectedDocumentType() === 'ALL' || selectedDocumentType() === 'RECEIPT') {
              <th class="p-3.5 text-right whitespace-nowrap">Tổng tiền</th>
            }
            <th class="p-3.5 text-center whitespace-nowrap">Trạng thái</th>
            <th class="p-3.5 text-left whitespace-nowrap">Ngày tạo</th>
            <th class="p-3.5 text-center whitespace-nowrap">Thao tác</th>
          </tr>
        </ng-template>

        <ng-template pTemplate="body" let-row>
          <tr class="border-b border-greyScale-100 text-sm text-greyScale-700 hover:bg-greyScale-50">
            <td class="p-3.5 font-mono font-bold text-primary-400">{{ row.documentNumber }}</td>
            <td class="p-3.5">
              <span class="px-2 py-0.5 rounded text-[10px] font-semibold bg-greyScale-100 text-greyScale-700">
                {{ row.documentType }}
              </span>
            </td>
            <td class="p-3.5 text-greyScale-800 font-medium">{{ row.storeName || row.storeId }}</td>
            @if (selectedDocumentType() === 'TRANSFER') {
              <td class="p-3.5 text-greyScale-800 font-medium">{{ row.targetStoreName || row.targetStoreId }}</td>
            }
            <td class="p-3.5 text-right font-mono">{{ row.totalItems }}</td>
            <td class="p-3.5 text-right font-mono font-bold text-greyScale-900">{{ row.totalQuantity | number: '1.0-2' }}</td>
            @if (selectedDocumentType() === 'ALL' || selectedDocumentType() === 'RECEIPT') {
              <td class="p-3.5 text-right font-mono font-bold text-emerald-700">
                {{ row.totalAmount != null ? (row.totalAmount | currency: 'VND' : 'symbol' : '1.0-0') : '-' }}
              </td>
            }
            <td class="p-3.5 text-center">
              <p-tag
                [value]="row.status"
                [severity]="getStatusSeverity(row.status)"
              ></p-tag>
            </td>
            <td class="p-3.5 font-mono text-xs text-greyScale-500">{{ row.createdAt | date: 'dd/MM/yyyy HH:mm' }}</td>
            <td class="p-3.5 text-center">
              <button
                class="px-2.5 py-1 text-xs text-primary-400 hover:text-primary-500 bg-primary-25 hover:bg-primary-50 rounded font-semibold cursor-pointer border border-primary-200 transition"
                (click)="viewDetail.emit(row)"
                title="Xem chi tiết"
              >
                <i class="pi pi-eye mr-1"></i>Chi tiết
              </button>
            </td>
          </tr>
        </ng-template>

        <ng-template pTemplate="emptymessage">
          <tr>
            <td [attr.colspan]="selectedDocumentType() === 'TRANSFER' ? 10 : 9" class="p-8 text-center text-greyScale-400">
              <i class="pi pi-file-excel text-3xl mb-2 block text-greyScale-300"></i>
              <span>Không có chứng từ nào phù hợp với bộ lọc.</span>
            </td>
          </tr>
        </ng-template>
      </p-table>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryDocumentsTableComponent {
  rows = input<UnifiedStockDocumentDto[]>([]);
  selectedDocumentType = input<StockDocumentType>('ALL');
  totalRecords = input<number>(0);
  pageSize = input<number>(10);
  isLoading = input<boolean>(false);

  lazyLoad = output<any>();
  viewDetail = output<UnifiedStockDocumentDto>();

  getStatusSeverity = getDocumentStatusSeverity;
}

