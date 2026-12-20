import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  output,
  signal,
} from '@angular/core';
import { productImageThumbnailUrl } from '@pos-advance/shared';
import {
  PosCatalogItem,
  PosUnitOption,
  defaultUnit,
  isServiceItem,
} from '../pos-catalog.types';

/**
 * Thẻ sản phẩm chỉ hiển thị (6B-1a): bấm để chọn/mở rộng xem các đơn
 * vị bán kèm giá và tồn từng đơn vị. Chưa có nút Thêm giỏ; nối giỏ ở
 * 6B-1b. Ảnh render qua thumbnail helper dùng chung, chỉ đọc imageUrl.
 */
@Component({
  selector: 'app-pos-product-card',
  standalone: true,
  templateUrl: './pos-product-card.component.html',
  styleUrl: './pos-product-card.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PosProductCardComponent {
  readonly item = input.required<PosCatalogItem>();
  readonly selected = input(false);
  readonly expanded = input(false);
  readonly highlightedUnitCode = input<string | null>(null);
  readonly select = output<PosCatalogItem>();

  readonly imageFailed = signal(false);
  readonly unit = computed(() => defaultUnit(this.item()));
  readonly service = computed(() => isServiceItem(this.item()));
  readonly thumbnailUrl = computed(() => {
    const url = this.item().imageUrl;
    return url ? productImageThumbnailUrl(url, 240, 240) : null;
  });

  onSelect(): void {
    this.select.emit(this.item());
  }

  onImageError(): void {
    this.imageFailed.set(true);
  }

  priceLabel(unit: PosUnitOption | null): string {
    if (!unit || !unit.priceConfigured || unit.effectivePrice === null) {
      return 'Chưa cấu hình giá';
    }
    return formatPosPrice(unit.effectivePrice, unit.currencyCode);
  }

  stockLabel(unit: PosUnitOption | null): string {
    if (this.service() || !unit || unit.stockStatus === 'UNTRACKED') {
      return this.item().productKind === 'SERVICE'
        ? 'Dịch vụ'
        : 'Không theo dõi tồn';
    }
    if (unit.stockStatus === 'OUT_OF_STOCK' || (unit.sellableQuantity ?? 0) <= 0) {
      return 'Hết tồn';
    }
    return `Tồn ${formatPosQuantity(unit.sellableQuantity)} ${unitLabel(unit)}`;
  }

  unitLabel = unitLabel;
}

export function unitLabel(unit: PosUnitOption): string {
  return unit.displayName || unit.symbol || unit.unitCode;
}

/** Giá 0 hiện "0"; không tự tính lại tiền ở Frontend. */
export function formatPosPrice(value: number, currencyCode: string | null): string {
  const formatted = new Intl.NumberFormat('vi-VN', {
    maximumFractionDigits: 2,
  }).format(value);
  return currencyCode && currencyCode !== 'VND'
    ? `${formatted} ${currencyCode}`
    : `${formatted} ₫`;
}

export function formatPosQuantity(value: number | null): string {
  if (value === null) {
    return '—';
  }
  return new Intl.NumberFormat('vi-VN', {
    maximumFractionDigits: 4,
  }).format(value);
}
