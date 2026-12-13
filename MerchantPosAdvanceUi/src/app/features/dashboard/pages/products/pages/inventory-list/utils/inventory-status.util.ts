import {
  InventoryStockStatus,
  ReconciliationStatus,
} from '../../../../../../../shared/interfaces/inventory-management.interface';

export function getStockStatusLabel(status: InventoryStockStatus): string {
  switch (status) {
    case 'IN_STOCK':
      return 'Còn hàng';
    case 'LOW_STOCK':
      return 'Sắp hết';
    case 'OUT_OF_STOCK':
      return 'Hết hàng';
    case 'NEGATIVE_STOCK':
      return 'Âm kho';
    case 'TRACKED_NO_BALANCE':
      return 'Chưa có số dư';
    case 'UNTRACKED':
      return 'Không quản lý tồn';
    case 'OUT_OF_STORE_SCOPE':
      return 'Ngoài phạm vi CH';
    default:
      return status;
  }
}

export function getStockStatusSeverity(
  status: InventoryStockStatus,
): 'success' | 'warn' | 'danger' | 'info' | 'secondary' {
  switch (status) {
    case 'IN_STOCK':
      return 'success';
    case 'LOW_STOCK':
      return 'warn';
    case 'OUT_OF_STOCK':
    case 'NEGATIVE_STOCK':
      return 'danger';
    case 'TRACKED_NO_BALANCE':
      return 'info';
    case 'UNTRACKED':
    case 'OUT_OF_STORE_SCOPE':
    default:
      return 'secondary';
  }
}

export function getReconciliationStatusLabel(status: ReconciliationStatus): string {
  switch (status) {
    case 'MATCHED':
      return 'Khớp (Matched)';
    case 'MISMATCHED':
      return 'Sai lệch (Mismatched)';
    case 'INSUFFICIENT_HISTORY':
      return 'Thiếu đầu kỳ (No History)';
    case 'UNSUPPORTED_POLICY':
      return 'Không theo dõi tồn';
    default:
      return status;
  }
}

export function getReconciliationStatusSeverity(
  status: ReconciliationStatus,
): 'success' | 'warn' | 'danger' | 'secondary' {
  switch (status) {
    case 'MATCHED':
      return 'success';
    case 'MISMATCHED':
      return 'danger';
    case 'INSUFFICIENT_HISTORY':
      return 'warn';
    case 'UNSUPPORTED_POLICY':
    default:
      return 'secondary';
  }
}

export function getDocumentStatusSeverity(
  status: string,
): 'success' | 'warn' | 'danger' | 'info' | 'secondary' {
  switch (status) {
    case 'POSTED':
    case 'RECEIVED':
      return 'success';
    case 'IN_TRANSIT':
    case 'DISPATCHED':
      return 'warn';
    case 'CANCELLED':
      return 'danger';
    default:
      return 'info';
  }
}

