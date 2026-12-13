import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Transactions } from './main.component';
import { FinanceManagementService } from '../../../../core/services/finance/finance-management.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import {
  PaymentTransactionDto,
  PaymentTransactionDetailDto,
} from '../../../../shared/interfaces/finance-management.interface';

describe('Transactions Component - POS Payment Transactions Hub', () => {
  let fixture: ComponentFixture<Transactions>;
  let component: Transactions;
  let mockFinanceService: {
    getPayments: ReturnType<typeof vi.fn>;
    getPaymentDetail: ReturnType<typeof vi.fn>;
  };
  let mockStoreContext: {
    currentStoreId: ReturnType<typeof signal<string | null>>;
  };

  const mockTransaction1: PaymentTransactionDto = {
    id: 'tx-1',
    storeId: 'store-1',
    storeName: 'Chi nhánh Quận 1',
    orderId: 'order-1',
    orderCode: 'ORD-001',
    orderStatus: 'PAID',
    orderTotalAmount: 150000,
    payosOrderCode: 1001,
    grossAmount: 150000,
    refundAmount: 0,
    netAmount: 150000,
    paymentMethod: 'PAYOS',
    status: 'SUCCESS',
    reconciliationStatus: 'MATCHED',
    createdAt: '2026-11-18T10:00:00Z',
    paidAt: '2026-11-18T10:01:00Z',
  };

  const mockDetail1: PaymentTransactionDetailDto = {
    ...mockTransaction1,
    merchantId: 'merchant-1',
    storeAddress: '123 Nguyễn Huệ, Q1, TP.HCM',
    orderCreatedAt: '2026-11-18T09:59:00Z',
    reconciliationNote: 'Khớp số tiền giao dịch PayOS',
    bankCode: 'MB',
    bankAccountNumberMasked: '**** **** 1234',
    bankAccountName: 'NGUYEN VAN A',
  };

  beforeEach(() => {
    mockStoreContext = {
      currentStoreId: signal('store-1'),
    };

    mockFinanceService = {
      getPayments: vi.fn().mockReturnValue(
        of({
          content: [mockTransaction1],
          totalElements: 1,
          totalPages: 1,
        }),
      ),
      getPaymentDetail: vi.fn().mockReturnValue(of(mockDetail1)),
    };

    TestBed.configureTestingModule({
      imports: [Transactions],
      providers: [
        provideRouter([]),
        { provide: FinanceManagementService, useValue: mockFinanceService },
        { provide: StoreContextService, useValue: mockStoreContext },
      ],
    });

    fixture = TestBed.createComponent(Transactions);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo thành công và tải danh sách giao dịch', () => {
    expect(component).toBeTruthy();
    expect(mockFinanceService.getPayments).toHaveBeenCalled();
    expect(component.transactions().length).toBe(1);
    expect(component.totalRecords()).toBe(1);
    expect(component.transactions()[0].orderCode).toBe('ORD-001');
  });

  it('thay đổi bộ lọc trạng thái và phương thức thanh toán', () => {
    component.onStatusChange('SUCCESS');
    expect(component.statusFilter()).toBe('SUCCESS');

    component.onMethodChange('PAYOS');
    expect(component.methodFilter()).toBe('PAYOS');
  });

  it('mở modal xem chi tiết giao dịch khi người dùng chọn', () => {
    component.viewDetail(mockTransaction1);
    expect(component.isDetailOpen()).toBe(true);
    expect(mockFinanceService.getPaymentDetail).toHaveBeenCalledWith('tx-1');
    expect(component.selectedDetail()).toEqual(mockDetail1);

    component.closeDetail();
    expect(component.isDetailOpen()).toBe(false);
    expect(component.selectedDetail()).toBeNull();
  });

  it('xử lý trạng thái lỗi và thử lại thành công', () => {
    mockFinanceService.getPayments.mockReturnValueOnce(throwError(() => new Error('Network error')));
    component.retry();
    fixture.detectChanges();

    expect(component.errorMessage()).toBe('Không thể tải lịch sử giao dịch POS. Vui lòng thử lại sau.');
    expect(component.transactions().length).toBe(0);
  });
});
