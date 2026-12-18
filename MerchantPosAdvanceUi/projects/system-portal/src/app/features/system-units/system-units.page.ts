import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SystemApiService } from '../../core/system-api.service';

interface SystemUnitRow {
  code: string;
  displayName: string;
  symbol: string;
  unitGroup: string;
  status: 'ACTIVE' | 'INACTIVE';
  decimalPrecision: number;
  allowFractional: boolean;
  standardBaseCode?: string | null;
  standardFactor?: number | null;
  version: number;
}

interface UnitDependency {
  code: string;
  productBaseCount: number;
  conversionCount: number;
  orderItemCount: number;
  inUse: boolean;
}

const UNIT_GROUPS = ['COUNT', 'PACKAGING', 'MASS', 'VOLUME', 'LENGTH', 'AREA', 'TIME', 'SERVICE'] as const;

/**
 * Trang quản trị danh mục Đơn vị tính chuẩn cấp SYSTEM (CP-02).
 * Chỉ dành cho System Portal (Backend kiểm tra SYSTEM_UNIT_MANAGEMENT).
 */
@Component({
  selector: 'app-system-units-page',
  standalone: true,
  imports: [CommonModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="p-4 sm:p-6 flex flex-col gap-5 max-w-6xl mx-auto">
      <header class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="text-xl font-bold text-greyScale-900">Danh mục Đơn vị tính chuẩn (SYSTEM)</h1>
          <p class="text-sm text-greyScale-600">
            Quản lý đơn vị tính chuẩn dùng chung toàn hệ thống. Đơn vị đã tham chiếu không thể xóa vật lý hoặc đổi nhóm đo lường.
          </p>
        </div>
        <button
          type="button"
          class="px-3.5 py-2 text-sm font-semibold rounded-lg bg-primary-100 text-white"
          (click)="startCreate()"
        >
          + Thêm đơn vị chuẩn
        </button>
      </header>

      @if (errorMessage()) {
        <div class="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {{ errorMessage() }}
        </div>
      }
      @if (successMessage()) {
        <div class="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-800">
          {{ successMessage() }}
        </div>
      }

      <!-- Bộ lọc -->
      <div class="flex flex-wrap items-center gap-3">
        <input
          type="search"
          placeholder="Tìm theo mã, tên, ký hiệu..."
          class="px-3 py-2 text-sm rounded-lg border border-greyScale-200 bg-white min-w-[220px]"
          [ngModel]="keyword()"
          (ngModelChange)="keyword.set($event)"
          (keyup.enter)="load()"
        />
        <select
          class="px-3 py-2 text-sm rounded-lg border border-greyScale-200 bg-white"
          [ngModel]="groupFilter()"
          (ngModelChange)="groupFilter.set($event); load()"
        >
          <option value="">Tất cả nhóm đo lường</option>
          @for (g of unitGroups; track g) {
            <option [value]="g">{{ g }}</option>
          }
        </select>
        <select
          class="px-3 py-2 text-sm rounded-lg border border-greyScale-200 bg-white"
          [ngModel]="statusFilter()"
          (ngModelChange)="statusFilter.set($event); load()"
        >
          <option value="">Mọi trạng thái</option>
          <option value="ACTIVE">ACTIVE</option>
          <option value="INACTIVE">INACTIVE</option>
        </select>
        <button
          type="button"
          class="px-3 py-2 text-sm rounded-lg border border-greyScale-300 bg-white"
          (click)="load()"
        >
          Tải lại
        </button>
      </div>

      <!-- Form tạo / chỉnh sửa tối thiểu -->
      @if (editorOpen()) {
        <div class="rounded-xl border border-greyScale-200 bg-white p-4 flex flex-col gap-3">
          <h2 class="text-sm font-bold text-greyScale-900">
            {{ editingCode() ? 'Chỉnh sửa đơn vị ' + editingCode() : 'Tạo đơn vị tính chuẩn mới' }}
          </h2>
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <input
              type="text"
              placeholder="Mã chuẩn (VD: BOTTLE)"
              class="px-3 py-2 text-sm font-mono uppercase rounded-lg border border-greyScale-200"
              [disabled]="!!editingCode()"
              [ngModel]="formCode()"
              (ngModelChange)="formCode.set($event)"
            />
            <input
              type="text"
              placeholder="Tên hiển thị (VD: Chai)"
              class="px-3 py-2 text-sm rounded-lg border border-greyScale-200"
              [ngModel]="formDisplayName()"
              (ngModelChange)="formDisplayName.set($event)"
            />
            <input
              type="text"
              placeholder="Ký hiệu (VD: chai)"
              class="px-3 py-2 text-sm rounded-lg border border-greyScale-200"
              [ngModel]="formSymbol()"
              (ngModelChange)="formSymbol.set($event)"
            />
            <select
              class="px-3 py-2 text-sm rounded-lg border border-greyScale-200 bg-white"
              [ngModel]="formGroup()"
              (ngModelChange)="formGroup.set($event)"
            >
              @for (g of unitGroups; track g) {
                <option [value]="g">{{ g }}</option>
              }
            </select>
            <label class="flex items-center gap-2 text-sm text-greyScale-800">
              <input
                type="checkbox"
                [ngModel]="formAllowFractional()"
                (ngModelChange)="onFractionalToggle($event)"
              />
              Cho phép số thập phân
            </label>
            <input
              type="number"
              min="0"
              max="4"
              placeholder="Số chữ số thập phân (0-4)"
              class="px-3 py-2 text-sm rounded-lg border border-greyScale-200"
              [disabled]="!formAllowFractional()"
              [ngModel]="formPrecision()"
              (ngModelChange)="formPrecision.set($event)"
            />
          </div>
          <div class="flex items-center justify-end gap-2">
            <button type="button" class="px-3 py-1.5 text-sm rounded border border-greyScale-300" (click)="editorOpen.set(false)">
              Hủy
            </button>
            <button
              type="button"
              [disabled]="isSaving()"
              class="px-3.5 py-1.5 text-sm font-semibold rounded bg-primary-100 text-white disabled:opacity-50"
              (click)="save()"
            >
              {{ isSaving() ? 'Đang lưu...' : 'Lưu đơn vị' }}
            </button>
          </div>
        </div>
      }

      @if (selectedDeps(); as dep) {
        <div class="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900">
          Tham chiếu đơn vị <strong class="font-mono">{{ dep.code }}</strong>:
          {{ dep.productBaseCount }} sản phẩm gốc · {{ dep.conversionCount }} quy đổi bán · {{ dep.orderItemCount }} dòng đơn hàng.
        </div>
      }

      <!-- Bảng danh sách -->
      <div class="overflow-x-auto rounded-xl border border-greyScale-200 bg-white">
        <table class="w-full text-left text-sm">
          <thead class="bg-greyScale-50 border-b border-greyScale-200 text-xs uppercase text-greyScale-600">
            <tr>
              <th class="px-3 py-2.5">Mã</th>
              <th class="px-3 py-2.5">Tên hiển thị</th>
              <th class="px-3 py-2.5">Ký hiệu</th>
              <th class="px-3 py-2.5">Nhóm</th>
              <th class="px-3 py-2.5">Thập phân</th>
              <th class="px-3 py-2.5">Trạng thái</th>
              <th class="px-3 py-2.5 text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody>
            @for (u of units(); track u.code) {
              <tr class="border-b border-greyScale-100">
                <td class="px-3 py-2 font-mono font-semibold">{{ u.code }}</td>
                <td class="px-3 py-2">{{ u.displayName }}</td>
                <td class="px-3 py-2">{{ u.symbol }}</td>
                <td class="px-3 py-2">{{ u.unitGroup }}</td>
                <td class="px-3 py-2">{{ u.allowFractional ? u.decimalPrecision + ' số' : 'Nguyên' }}</td>
                <td class="px-3 py-2">
                  <span
                    class="px-2 py-0.5 rounded-full text-xs font-semibold"
                    [class.bg-emerald-50]="u.status === 'ACTIVE'"
                    [class.text-emerald-700]="u.status === 'ACTIVE'"
                    [class.bg-greyScale-100]="u.status !== 'ACTIVE'"
                    [class.text-greyScale-600]="u.status !== 'ACTIVE'"
                  >
                    {{ u.status }}
                  </span>
                </td>
                <td class="px-3 py-2 text-right flex justify-end gap-2">
                  <button type="button" class="text-xs underline text-greyScale-700" (click)="inspectDeps(u.code)">
                    Kiểm tra dùng
                  </button>
                  <button type="button" class="text-xs underline text-primary-100" (click)="startEdit(u)">
                    Sửa
                  </button>
                  <button type="button" class="text-xs underline text-amber-700" (click)="toggleStatus(u)">
                    {{ u.status === 'ACTIVE' ? 'Ngưng' : 'Kích hoạt' }}
                  </button>
                </td>
              </tr>
            } @empty {
              <tr>
                <td colspan="7" class="px-4 py-6 text-center text-greyScale-500">
                  {{ isLoading() ? 'Đang tải danh mục đơn vị chuẩn...' : 'Không có đơn vị phù hợp.' }}
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
})
export class SystemUnitsPageComponent implements OnInit {
  private readonly api = inject(SystemApiService);

  readonly unitGroups = UNIT_GROUPS;
  readonly units = signal<SystemUnitRow[]>([]);
  readonly isLoading = signal(false);
  readonly isSaving = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly successMessage = signal<string | null>(null);
  readonly selectedDeps = signal<UnitDependency | null>(null);

  readonly keyword = signal('');
  readonly groupFilter = signal('');
  readonly statusFilter = signal('');

  readonly editorOpen = signal(false);
  readonly editingCode = signal<string | null>(null);
  readonly editingVersion = signal<number>(0);
  readonly formCode = signal('');
  readonly formDisplayName = signal('');
  readonly formSymbol = signal('');
  readonly formGroup = signal<string>('COUNT');
  readonly formAllowFractional = signal(false);
  readonly formPrecision = signal(0);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.api
      .listSystemUnits({
        keyword: this.keyword(),
        unitGroup: this.groupFilter(),
        status: this.statusFilter(),
      })
      .subscribe({
        next: (res) => {
          const data = ((res as { data?: unknown })?.data ?? res) as { content?: SystemUnitRow[] };
          this.units.set(data?.content ?? []);
          this.isLoading.set(false);
        },
        error: (err) => {
          this.isLoading.set(false);
          this.errorMessage.set(err?.error?.message || 'Không thể tải danh mục đơn vị tính chuẩn.');
        },
      });
  }

  startCreate(): void {
    this.editingCode.set(null);
    this.editingVersion.set(0);
    this.formCode.set('');
    this.formDisplayName.set('');
    this.formSymbol.set('');
    this.formGroup.set('COUNT');
    this.formAllowFractional.set(false);
    this.formPrecision.set(0);
    this.editorOpen.set(true);
  }

  startEdit(u: SystemUnitRow): void {
    this.editingCode.set(u.code);
    this.editingVersion.set(u.version);
    this.formCode.set(u.code);
    this.formDisplayName.set(u.displayName);
    this.formSymbol.set(u.symbol);
    this.formGroup.set(u.unitGroup);
    this.formAllowFractional.set(u.allowFractional);
    this.formPrecision.set(u.decimalPrecision);
    this.editorOpen.set(true);
  }

  onFractionalToggle(checked: boolean): void {
    this.formAllowFractional.set(checked);
    if (!checked) this.formPrecision.set(0);
  }

  save(): void {
    this.isSaving.set(true);
    this.errorMessage.set(null);
    this.successMessage.set(null);
    const code = this.editingCode();
    const obs = code
      ? this.api.updateSystemUnit(code, {
          version: this.editingVersion(),
          displayName: this.formDisplayName().trim(),
          symbol: this.formSymbol().trim(),
          unitGroup: this.formGroup(),
          allowFractional: this.formAllowFractional(),
          decimalPrecision: this.formAllowFractional() ? Number(this.formPrecision()) : 0,
        })
      : this.api.createSystemUnit({
          code: this.formCode().trim().toUpperCase(),
          displayName: this.formDisplayName().trim(),
          symbol: this.formSymbol().trim(),
          unitGroup: this.formGroup(),
          allowFractional: this.formAllowFractional(),
          decimalPrecision: this.formAllowFractional() ? Number(this.formPrecision()) : 0,
        });
    obs.subscribe({
      next: () => {
        this.isSaving.set(false);
        this.editorOpen.set(false);
        this.successMessage.set(code ? `Đã cập nhật đơn vị ${code}.` : 'Đã tạo đơn vị tính chuẩn.');
        this.load();
      },
      error: (err) => {
        this.isSaving.set(false);
        this.errorMessage.set(err?.error?.message || 'Lưu đơn vị tính thất bại.');
      },
    });
  }

  toggleStatus(u: SystemUnitRow): void {
    const next = u.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.api.changeSystemUnitStatus(u.code, next, u.version).subscribe({
      next: () => {
        this.successMessage.set(`Đã chuyển ${u.code} sang ${next}.`);
        this.load();
      },
      error: (err) => this.errorMessage.set(err?.error?.message || 'Không thể đổi trạng thái đơn vị.'),
    });
  }

  inspectDeps(code: string): void {
    this.api.getSystemUnitDependencies(code).subscribe({
      next: (res) => {
        const data = ((res as { data?: unknown })?.data ?? res) as UnitDependency;
        this.selectedDeps.set(data);
      },
      error: () => this.errorMessage.set('Không thể kiểm tra phụ thuộc của đơn vị.'),
    });
  }
}
