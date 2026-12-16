import { Injectable, inject } from '@angular/core';
import { OrderService } from '../services/orders/order.service';
import { PosService } from '../services/orders/pos.service';
import { ProductManagementQueryService } from '../services/products/product-management-query.service';
import { ProductService } from '../services/products/products.service';
import { LedgerService } from '../services/finance/ledger.service';
import { AiAssistantService } from '../services/ai/ai-assistant.service';

/**
 * Xóa toàn bộ dữ liệu nghiệp vụ trong bộ nhớ và storage tạm khi nhân viên
 * mất quyền vận hành (ngoài ca / đóng ca / đổi workspace / đăng xuất).
 */
@Injectable({ providedIn: 'root' })
export class BusinessStateResetService {
  private readonly orders = inject(OrderService);
  private readonly pos = inject(PosService);
  private readonly productQueries = inject(ProductManagementQueryService);
  private readonly products = inject(ProductService);
  private readonly ledger = inject(LedgerService);
  private readonly ai = inject(AiAssistantService);

  clearInMemory(): void {
    this.orders.clear();
    this.productQueries.clear();
    this.pos.clearTransientState();
    this.products.clear();
    this.ledger.clear();
    this.ai.clear();
  }

  clearClosedShiftStorage(scope?: {
    merchantId?: string | null;
    domain?: string | null;
    membershipId?: string | null;
    storeId?: string | null;
    subjectId?: string | null;
  }): void {
    this.pos.clearClosedStorage();
    try {
      const prefix = scope
        ? `pos_parked_orders_${scope.merchantId ?? ''}_${scope.domain ?? ''}_${scope.membershipId ?? ''}_${scope.storeId ?? ''}_${scope.subjectId ?? ''}`
        : 'pos_parked_orders_';
      const toDelete: string[] = [];
      for (let i = 0; i < sessionStorage.length; i++) {
        const key = sessionStorage.key(i);
        if (key && key.startsWith(prefix)) {
          toDelete.push(key);
        }
      }
      toDelete.forEach((key) => sessionStorage.removeItem(key));
    } catch {
      /* Bỏ qua nếu sessionStorage bị khóa. */
    }
  }
}
