import { Component, inject, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of } from 'rxjs';
import { UnitOfMeasureService } from '../../../../../../core/services/products/unit-of-measure.service';

@Component({
  selector: 'app-product-unit-select',
  imports: [FormsModule],
  template: `
    <select [id]="inputId()" aria-label="Đơn vị tính" [ngModel]="value()" [ngModelOptions]="{ standalone: true }"
      (ngModelChange)="valueChange.emit($event)" [disabled]="!catalog().units.length"
      class="w-full rounded-lg border border-greyScale-200 bg-greyScale-0 px-3 py-2 text-sm">
      <option value="">{{ catalog().hint }}</option>
      @if (existingCode() && !hasExistingUnit()) {
        <option [value]="existingCode()" disabled>{{ existingCode() }} (đang dùng)</option>
      }
      @for (unit of catalog().units; track unit.code) {
        <option [value]="unit.code">{{ unit.displayName }} ({{ unit.code }})</option>
      }
    </select>
    @if (!catalog().units.length && existingCode()) {
      <small role="status">{{ catalog().hint }}</small>
    }
  `,
})
export class ProductUnitSelectComponent {
  readonly inputId = input.required<string>();
  readonly value = input('');
  readonly existingCode = input('');
  readonly valueChange = output<string>();
  readonly catalog = toSignal(inject(UnitOfMeasureService).listCanonicalUnits({ includeInactive: false }).pipe(
    map(units => ({ units, hint: units.length ? 'Chọn đơn vị tính' : 'Chưa có đơn vị tính đang hoạt động' })),
    catchError(() => of({ units: [], hint: 'Không tải được danh sách đơn vị tính' })),
  ), { initialValue: { units: [], hint: 'Đang tải đơn vị tính…' } });

  hasExistingUnit(): boolean {
    return this.catalog().units.some(unit => unit.code === this.existingCode());
  }
}
