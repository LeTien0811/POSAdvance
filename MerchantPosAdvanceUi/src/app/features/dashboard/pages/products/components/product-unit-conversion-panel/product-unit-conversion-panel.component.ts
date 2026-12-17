import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import {
  CanonicalUnit,
  formatConversionPreview,
  ProductUnitConversion,
  UnitOfMeasureService,
} from '../../../../../../core/services/products/unit-of-measure.service';

/**
 * Bảng cấu hình quy đổi đơn vị bán cho từng Product (CP-02).
 * Đơn giản cho SME: thu gọn mặc định nếu chưa có quy cách bán, chỉ mở khi người dùng cần thêm.
 */
@Component({
  selector: 'app-product-unit-conversion-panel',
  standalone: true,
  imports: [CommonModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="rounded-lg border border-greyScale-200 bg-greyScale-50/60 p-3 flex flex-col gap-3">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p class="text-sm font-bold text-greyScale-900">Đơn vị bán &amp; Quy đổi theo sản phẩm</p>
          <p class="text-xs text-greyScale-600">
            Đơn vị cơ sở: <span class="font-mono font-semibold text-greyScale-900">{{ baseUnitCode() }}</span>
            @if (conversions().length > 0) {
              <span>· {{ conversions().length }} quy cách bán</span>
            }
          </p>
        </div>
        <button
          type="button"
          class="px-2.5 py-1 text-xs font-semibold rounded-md border border-greyScale-300 bg-white text-greyScale-800 hover:bg-greyScale-100"
          (click)="expanded.set(!expanded())"
        >
          {{ expanded() ? 'Thu gọn' : (conversions().length > 0 ? 'Quản lý quy đổi' : '+ Thêm quy cách bán') }}
        </button>
      </div>

      @if (expanded()) {
        @if (errorMessage()) {
          <div class="text-xs text-alertError-100 bg-red-50 border border-red-200 rounded px-2.5 py-1.5">
            {{ errorMessage() }}
          </div>
        }

        @if (isLoading()) {
          <p class="text-xs text-greyScale-500">Đang tải danh sách đơn vị quy đổi...</p>
        } @else {
          @if (conversions().length > 0) {
            <div class="flex flex-col gap-2">
              @for (c of conversions(); track c.id) {
                <div class="flex flex-wrap items-center justify-between gap-2 rounded-md border border-greyScale-200 bg-white px-3 py-2 text-xs">
                  <div class="flex flex-col">
                    <span class="font-semibold text-greyScale-900">
                      {{ c.sellingUnitName }} ({{ c.sellingUnitSymbol }}) — <span class="font-mono">{{ c.sellingUnitCode }}</span>
                    </span>
                    <span class="text-greyScale-600">
                      {{ previewFor(c.sellingUnitName, c.conversionFactor) }}
                      @if (c.referencedByOrders) {
                        <span class="ml-1 text-amber-700 font-medium">(Đã phát sinh đơn hàng)</span>
                      }
                    </span>
                  </div>
                  <div class="flex items-center gap-2">
                    <span
                      class="px-2 py-0.5 rounded-full font-semibold"
                      [class.bg-emerald-50]="c.status === 'ACTIVE'"
                      [class.text-emerald-700]="c.status === 'ACTIVE'"
                      [class.bg-greyScale-100]="c.status !== 'ACTIVE'"
                      [class.text-greyScale-600]="c.status !== 'ACTIVE'"
                    >
                      {{ c.status === 'ACTIVE' ? 'Đang dùng' : 'Ngưng dùng' }}
                    </span>
                    @if (!c.referencedByOrders) {
                      <button
                        type="button"
                        [disabled]="isSaving()"
                        class="px-2 py-1 rounded border border-greyScale-300 text-greyScale-700 hover:bg-greyScale-100"
                        (click)="startEditFactor(c)"
                      >
                        Sửa hệ số
                      </button>
                    }
                    <button
                      type="button"
                      [disabled]="isSaving()"
                      class="px-2 py-1 rounded border border-greyScale-300 text-greyScale-700 hover:bg-greyScale-100"
                      (click)="toggleStatus(c)"
                    >
                      {{ c.status === 'ACTIVE' ? 'Ngưng' : 'Kích hoạt' }}
                    </button>
                  </div>
                </div>
                @if (editingId() === c.id) {
                  <div class="flex flex-wrap items-center gap-2 rounded-md border border-primary-100/40 bg-white px-3 py-2 text-xs">
                    <span class="text-greyScale-700">1 {{ c.sellingUnitName }} =</span>
                    <input
                      type="number"
                      min="0.000001"
                      step="any"
                      class="w-28 px-2 py-1 rounded border border-greyScale-300 bg-white text-greyScale-900"
                      [ngModel]="editFactor()"
                      (ngModelChange)="editFactor.set($event)"
                    />
                    <span class="text-greyScale-700">{{ baseUnitCode() }}</span>
                    @if (editPreview(c)) {
                      <span class="text-primary-100 font-medium">Xem trước: {{ editPreview(c) }}</span>
                    }
                    <button
                      type="button"
                      [disabled]="isSaving() || !canSaveFactor(c)"
                      class="px-2.5 py-1 font-semibold rounded bg-primary-100 text-white disabled:opacity-50"
                      (click)="saveFactor(c)"
                    >
                      {{ isSaving() ? 'Đang lưu...' : 'Lưu hệ số' }}
                    </button>
                    <button
                      type="button"
                      [disabled]="isSaving()"
                      class="px-2 py-1 rounded border border-greyScale-300 text-greyScale-700 hover:bg-greyScale-100"
                      (click)="cancelEditFactor()"
                    >
                      Hủy
                    </button>
                  </div>
                }
              }
            </div>
          } @else {
            <p class="text-xs text-greyScale-500">
              Chưa có quy cách bán bổ sung. Sản phẩm hiện chỉ bán theo đơn vị cơ sở {{ baseUnitCode() }}.
            </p>
          }

          <!-- Form thêm quy cách bán mới -->
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-2 pt-2 border-t border-greyScale-200">
            <select
              class="px-2.5 py-1.5 text-xs rounded border border-greyScale-300 bg-white text-greyScale-900"
              [ngModel]="newSellingUnitCode()"
              (ngModelChange)="newSellingUnitCode.set($event)"
            >
              <option value="">Chọn đơn vị bán chuẩn...</option>
              @for (u of availableUnits(); track u.code) {
                <option [value]="u.code">{{ u.displayName }} ({{ u.symbol }}) — {{ u.code }}</option>
              }
            </select>
            <input
              type="number"
              min="0.000001"
              step="any"
              placeholder="Số lượng cơ sở (VD: 6, 24)"
              class="px-2.5 py-1.5 text-xs rounded border border-greyScale-300 bg-white text-greyScale-900"
              [ngModel]="newFactor()"
              (ngModelChange)="newFactor.set($event)"
            />
            <button
              type="button"
              [disabled]="isSaving() || !canAdd()"
              class="px-3 py-1.5 text-xs font-semibold rounded bg-primary-100 text-white disabled:opacity-50"
              (click)="addConversion()"
            >
              {{ isSaving() ? 'Đang lưu...' : 'Thêm quy đổi' }}
            </button>
          </div>
          @if (newPreview()) {
            <p class="text-xs text-primary-100 font-medium">Xem trước: {{ newPreview() }}</p>
          }
        }
      }
    </div>
  `,
})
export class ProductUnitConversionPanelComponent {
  private readonly uomService = inject(UnitOfMeasureService);
  private readonly destroyRef = inject(DestroyRef);

  readonly productId = input.required<string>();
  readonly baseUnitCode = input.required<string>();
  readonly canonicalUnits = input<CanonicalUnit[]>([]);

  readonly expanded = signal(false);
  readonly isLoading = signal(false);
  readonly isSaving = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly conversions = signal<ProductUnitConversion[]>([]);

  readonly newSellingUnitCode = signal('');
  readonly newFactor = signal<number | null>(null);
  // Chỉnh hệ số quy đổi tại chỗ; khóa khi đã có đơn hàng tham chiếu để không đổi lịch sử.
  readonly editingId = signal<string | null>(null);
  readonly editFactor = signal<number | null>(null);

  readonly availableUnits = computed(() => {
    const base = this.baseUnitCode().trim().toUpperCase();
    const existing = new Set(this.conversions().map((c) => c.sellingUnitCode.toUpperCase()));
    return this.canonicalUnits().filter(
      (u) => u.status === 'ACTIVE' && u.code.toUpperCase() !== base && !existing.has(u.code.toUpperCase()),
    );
  });

  readonly canAdd = computed(() => {
    const f = this.newFactor();
    return !!this.newSellingUnitCode() && typeof f === 'number' && Number.isFinite(f) && f > 0;
  });

  readonly newPreview = computed(() => {
    const unit = this.canonicalUnits().find((u) => u.code === this.newSellingUnitCode());
    return formatConversionPreview(unit?.displayName ?? '', this.newFactor(), this.baseUnitCode());
  });

  constructor() {
    effect(() => {
      const id = this.productId();
      if (id) {
        untracked(() => this.load(id));
      }
    });
  }

  previewFor(sellingName: string, factor: number): string {
    return formatConversionPreview(sellingName, factor, this.baseUnitCode());
  }

  load(productId: string): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.uomService
      .listProductConversions(productId, false)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (rows) => {
          this.conversions.set(rows);
          if (rows.length > 0) this.expanded.set(true);
        },
        error: () => this.errorMessage.set('Không thể tải danh sách quy đổi đơn vị bán.'),
      });
  }

  addConversion(): void {
    const f = this.newFactor();
    if (!this.canAdd() || f === null) return;
    this.isSaving.set(true);
    this.errorMessage.set(null);
    this.uomService
      .createProductConversion(this.productId(), {
        sellingUnitCode: this.newSellingUnitCode(),
        conversionFactor: f,
      })
      .pipe(
        finalize(() => this.isSaving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (created) => {
          this.conversions.update((list) => [...list, created]);
          this.newSellingUnitCode.set('');
          this.newFactor.set(null);
        },
        error: (err) => {
          const msg = err?.error?.message || err?.message || 'Không thể thêm quy đổi đơn vị bán.';
          this.errorMessage.set(msg);
        },
      });
  }

  startEditFactor(item: ProductUnitConversion): void {
    if (item.referencedByOrders) return;
    this.editingId.set(item.id);
    this.editFactor.set(item.conversionFactor);
    this.errorMessage.set(null);
  }

  cancelEditFactor(): void {
    this.editingId.set(null);
    this.editFactor.set(null);
  }

  canSaveFactor(item: ProductUnitConversion): boolean {
    const f = this.editFactor();
    return !item.referencedByOrders && typeof f === 'number' && Number.isFinite(f) && f > 0
      && f !== item.conversionFactor;
  }

  editPreview(item: ProductUnitConversion): string {
    return formatConversionPreview(item.sellingUnitName, this.editFactor(), this.baseUnitCode());
  }

  saveFactor(item: ProductUnitConversion): void {
    const f = this.editFactor();
    if (!this.canSaveFactor(item) || f === null) return;
    this.isSaving.set(true);
    this.errorMessage.set(null);
    this.uomService
      .updateProductConversion(this.productId(), item.id, {
        conversionFactor: f,
        version: item.version,
      })
      .pipe(
        finalize(() => this.isSaving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.conversions.update((list) => list.map((c) => (c.id === updated.id ? updated : c)));
          this.cancelEditFactor();
        },
        error: (err) => {
          const msg = err?.error?.message || err?.message || 'Không thể cập nhật hệ số quy đổi.';
          this.errorMessage.set(msg);
        },
      });
  }

  toggleStatus(item: ProductUnitConversion): void {
    const nextStatus = item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.isSaving.set(true);
    this.errorMessage.set(null);
    this.uomService
      .updateProductConversion(this.productId(), item.id, {
        status: nextStatus,
        version: item.version,
      })
      .pipe(
        finalize(() => this.isSaving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.conversions.update((list) => list.map((c) => (c.id === updated.id ? updated : c)));
        },
        error: (err) => {
          const msg = err?.error?.message || err?.message || 'Không thể cập nhật trạng thái đơn vị bán.';
          this.errorMessage.set(msg);
        },
      });
  }
}
