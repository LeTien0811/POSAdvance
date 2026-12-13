import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { CommonModule, CurrencyPipe, DecimalPipe } from '@angular/common';
import { TableModule } from 'primeng/table';
import { UnifiedStockDocumentDetailDto } from '../../../../../../../../shared/interfaces/inventory-management.interface';

@Component({
  selector: 'app-inventory-document-detail-modal',
  standalone: true,
  imports: [CommonModule, TableModule, CurrencyPipe, DecimalPipe],
  template: `
    @if (isOpen()) {
      <div
        class="fixed inset-0 z-[10000] flex items-center justify-center bg-black/40 backdrop-blur-xs p-4 overflow-y-auto"
        (click)="onBackdropClick($event)"
      >
        <div
          class="bg-white rounded-xl shadow-xl w-full max-w-3xl p-6 border border-greyScale-200 flex flex-col max-h-[90vh] my-auto"
          (click)="$event.stopPropagation()"
        >
          <!-- Modal Header -->
          <div class="flex items-center justify-between pb-3 border-b border-greyScale-100 mb-4 shrink-0">
            <div>
              <h3 class="text-base font-bold text-greyScale-900">
                Chi Tiết Chứng Từ:
                <span class="text-primary-400 font-mono">{{ documentDetail()?.documentNumber }}</span>
              </h3>
              <p class="text-xs text-greyScale-500 mt-0.5">
                Loại: <b>{{ documentDetail()?.documentType }}</b> | Chi nhánh: <b>{{ documentDetail()?.storeName }}</b>
                @if (documentDetail()?.targetStoreName) {
                  đến <b>{{ documentDetail()?.targetStoreName }}</b>
                }
              </p>
            </div>
            <button
              type="button"
              class="text-greyScale-400 hover:text-greyScale-700 text-lg cursor-pointer p-1 rounded-lg hover:bg-greyScale-50 transition"
              (click)="close.emit()"
              aria-label="Đóng chi tiết chứng từ"
            >
              <i class="pi pi-times"></i>
            </button>
          </div>

          <!-- Line items table using PrimeNG p-table -->
          <div class="flex-1 overflow-hidden rounded-lg border border-greyScale-100 mb-4 min-h-[180px] max-h-[320px] flex flex-col">
            <p-table
              [value]="documentDetail()?.items || []"
              [scrollable]="true"
              scrollHeight="260px"
              responsiveLayout="scroll"
              [rowHover]="true"
              styleClass="p-datatable-sm w-full bg-white text-greyScale-800"
            >
              <ng-template pTemplate="header">
                <tr class="bg-greyScale-50 text-xs text-greyScale-600 font-semibold border-b border-greyScale-200">
                  <th class="p-2.5">Sản phẩm</th>
                  <th class="p-2.5">SKU</th>
                  <th class="p-2.5">ĐVT</th>
                  <th class="p-2.5 text-right">Số lượng</th>
                  @if (documentDetail()?.documentType === 'RECEIPT') {
                    <th class="p-2.5 text-right">Đơn giá</th>
                    <th class="p-2.5 text-right">Thành tiền</th>
                  }
                </tr>
              </ng-template>
              <ng-template pTemplate="body" let-item>
                <tr class="border-b border-greyScale-50 hover:bg-greyScale-25 text-xs">
                  <td class="p-2.5 font-semibold text-greyScale-900">{{ item.productName }}</td>
                  <td class="p-2.5 font-mono text-greyScale-600">{{ item.sku || '-' }}</td>
                  <td class="p-2.5 text-greyScale-600">{{ item.unitCode }}</td>
                  <td class="p-2.5 text-right font-mono font-bold">{{ item.quantity | number: '1.0-2' }}</td>
                  @if (documentDetail()?.documentType === 'RECEIPT') {
                    <td class="p-2.5 text-right font-mono">{{ item.unitCost | currency: 'VND' : 'symbol' : '1.0-0' }}</td>
                    <td class="p-2.5 text-right font-mono font-bold text-emerald-700">{{ item.totalCost | currency: 'VND' : 'symbol' : '1.0-0' }}</td>
                  }
                </tr>
              </ng-template>
              <ng-template pTemplate="emptymessage">
                <tr>
                  <td [attr.colspan]="documentDetail()?.documentType === 'RECEIPT' ? 6 : 4" class="p-4 text-center text-greyScale-400">
                    Không có dòng sản phẩm nào trong chứng từ.
                  </td>
                </tr>
              </ng-template>
            </p-table>
          </div>

          <!-- Modal Footer -->
          <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-3 border-t border-greyScale-100 shrink-0">
            <div class="text-xs text-greyScale-600">
              Tổng cộng: <b class="text-greyScale-900 font-semibold">{{ documentDetail()?.totalQuantity | number: '1.0-2' }}</b> sản phẩm
              @if (documentDetail()?.totalAmount) {
                - Tổng tiền: <b class="text-emerald-700 font-semibold">{{ documentDetail()?.totalAmount | currency: 'VND' : 'symbol' : '1.0-0' }}</b>
              }
            </div>
            <button
              type="button"
              class="px-4 py-2 text-xs font-semibold rounded-lg border border-greyScale-200 bg-white hover:bg-greyScale-50 text-greyScale-700 cursor-pointer transition shadow-xs"
              (click)="close.emit()"
            >
              Đóng
            </button>
          </div>
        </div>
      </div>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InventoryDocumentDetailModalComponent {
  isOpen = input<boolean>(false);
  documentDetail = input<UnifiedStockDocumentDetailDto | null>(null);

  close = output<void>();

  onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget) {
      this.close.emit();
    }
  }
}

