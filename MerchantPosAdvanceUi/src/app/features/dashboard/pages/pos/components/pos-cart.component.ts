import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  output,
  signal,
} from '@angular/core';
import {
  PosCartLine,
  PosCartView,
  addDecimal,
  compareDecimal,
  isFrozenCart,
  parseQuantityInput,
} from '../pos-cart.types';
import { formatPosPrice, formatPosQuantity } from './pos-product-card.component';

export interface PosCartQuantityChange {
  line: PosCartLine;
  quantity: number;
  unitCode: string;
}

/**
 * Vùng giỏ bên phải (6B-1b): hiện dòng theo (sản phẩm, đơn vị),
 * sửa số lượng/đổi đơn vị/xóa dòng/hủy giỏ. Mọi số tiền lấy từ
 * Backend; thành phần này chỉ phát sự kiện, trang xếp hàng lệnh.
 * Giỏ FROZEN chỉ đọc kèm đếm ngược, không tự hủy chốt.
 */
@Component({
  selector: 'app-pos-cart',
  standalone: true,
  templateUrl: './pos-cart.component.html',
  styleUrl: './pos-cart.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PosCartComponent {
  readonly cart = input<PosCartView | null>(null);
  readonly loading = input(false);
  readonly busy = input(false);
  readonly notice = input<string | null>(null);
  /** Giây còn lại của giỏ chốt, trang đếm từ remainingSeconds server. */
  readonly frozenRemaining = input<number | null>(null);

  readonly quantityChange = output<PosCartQuantityChange>();
  readonly removeLine = output<PosCartLine>();
  readonly cancelCart = output<void>();

  /** Lỗi nhập số lượng theo dòng, hiện ngay dưới dòng đó. */
  readonly quantityErrors = signal<Readonly<Record<string, string>>>({});
  /** Chặn Enter rồi Blur commit trùng một lần sửa số lượng. */
  private lastCommitted = '';

  readonly frozen = computed(() => isFrozenCart(this.cart()));
  readonly lines = computed(() =>
    (this.cart()?.lines ?? []).filter((line) => line.status === 'ACTIVE'),
  );
  readonly totals = computed(() => this.cart()?.totals ?? null);
  readonly currencyCode = computed(
    () => this.totals()?.currencyCode ?? 'VND',
  );

  lineName(line: PosCartLine): string {
    return line.calculation?.productName || line.productId;
  }

  lineUnitLabel(line: PosCartLine): string {
    const unit = line.availableUnits.find(
      (option) => option.unitCode === line.unitCode,
    );
    return unit?.displayName || line.unitCode || '';
  }

  /** Đơn vị đã có dòng riêng của cùng sản phẩm: khóa để tránh trùng dòng. */
  unitUsedByOtherLine(line: PosCartLine, unitCode: string): boolean {
    return this.lines().some(
      (other) =>
        other.id !== line.id &&
        other.productId === line.productId &&
        other.unitCode === unitCode,
    );
  }

  priceLabel(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '—'
      : formatPosPrice(value, this.currencyCode());
  }

  quantityLabel(value: number | null): string {
    return formatPosQuantity(value);
  }

  frozenCountdownLabel(): string {
    const remaining = this.frozenRemaining();
    if (remaining === null) {
      return '';
    }
    const minutes = Math.floor(remaining / 60);
    const seconds = remaining % 60;
    return `${minutes}:${seconds.toString().padStart(2, '0')}`;
  }

  /** Chỉ commit khi Enter/Blur; mã vạch lọt vào ô bị chặn tại đây. */
  onQuantityCommit(line: PosCartLine, inputEl: HTMLInputElement): void {
    const parsed = parseQuantityInput(inputEl.value);
    if (parsed === null) {
      this.setQuantityError(
        line.id,
        'Số lượng chưa đúng. Nhập số dương, ví dụ 2 hoặc 1,5.',
      );
      inputEl.value = String(line.quantity);
      return;
    }
    this.setQuantityError(line.id, null);
    const signature = `${line.id}:${parsed}:${line.unitCode ?? ''}`;
    if (signature === this.lastCommitted) {
      return;
    }
    if (compareDecimal(parsed, line.quantity) === 0) {
      inputEl.value = String(line.quantity);
      return;
    }
    this.lastCommitted = signature;
    this.quantityChange.emit({
      line,
      quantity: parsed,
      unitCode: line.unitCode ?? '',
    });
  }

  onQuantityInput(): void {
    this.lastCommitted = '';
  }

  onStepQuantity(line: PosCartLine, delta: number): void {
    const next = addDecimal(line.quantity, delta);
    if (compareDecimal(next, 0) <= 0) {
      return;
    }
    this.setQuantityError(line.id, null);
    this.quantityChange.emit({
      line,
      quantity: next,
      unitCode: line.unitCode ?? '',
    });
  }

  onUnitChange(line: PosCartLine, unitCode: string): void {
    if (!unitCode || unitCode === line.unitCode) {
      return;
    }
    // Số lượng hiểu theo đơn vị mới, Backend tính lại toàn bộ.
    this.quantityChange.emit({ line, quantity: line.quantity, unitCode });
  }

  private setQuantityError(lineId: string, message: string | null): void {
    this.quantityErrors.update((errors) => {
      const next = { ...errors };
      if (message) {
        next[lineId] = message;
      } else {
        delete next[lineId];
      }
      return next;
    });
  }
}
