import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal, WritableSignal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { StockTransferPage } from './stock-transfer.page';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { UnifiedStockDocumentDto } from '../../../../../../shared/interfaces/inventory-management.interface';

describe('StockTransferPage (Fine-Grained Stock Transfer Permissions Wave 0.9)', () => {
  let component: StockTransferPage;
  let fixture: ComponentFixture<StockTransferPage>;
  let mockInventoryService: {
    getUnifiedDocuments: ReturnType<typeof vi.fn>;
    getDocumentDetails: ReturnType<typeof vi.fn>;
    dispatchStockTransfer: ReturnType<typeof vi.fn>;
    receiveStockTransfer: ReturnType<typeof vi.fn>;
    cancelStockTransfer: ReturnType<typeof vi.fn>;
    getReceiptProducts: ReturnType<typeof vi.fn>;
    createStockTransfer: ReturnType<typeof vi.fn>;
  };
  let currentStoreIdSignal: WritableSignal<string | null>;
  let isOwnerSignal: WritableSignal<boolean>;
  let isManagementSignal: WritableSignal<boolean>;
  let readySignal: WritableSignal<boolean>;
  let mockStoreContext: {
    currentStoreId: WritableSignal<string | null>;
    stores: ReturnType<typeof vi.fn>;
  };
  let mockAuthorization: {
    ready: WritableSignal<boolean>;
    isOwner: WritableSignal<boolean>;
    isManagement: WritableSignal<boolean>;
    can: ReturnType<typeof vi.fn>;
    canAtStore: ReturnType<typeof vi.fn>;
    hasStoreAccess: ReturnType<typeof vi.fn>;
  };

  const mockTransferDocAtoB: UnifiedStockDocumentDto = {
    id: 'trf-001',
    documentType: 'TRANSFER',
    documentNumber: 'TRF-20261118-001',
    storeId: 'store-a',
    storeName: 'Kho Tổng A',
    targetStoreId: 'store-b',
    targetStoreName: 'Chi nhánh B',
    status: 'DRAFT',
    totalItems: 3,
    totalQuantity: 30,
    totalAmount: 1500000,
    createdByMembershipId: 'mem-001',
    createdAt: '2026-11-18T08:00:00Z',
  };

  const mockTransferDocInTransit: UnifiedStockDocumentDto = {
    id: 'trf-002',
    documentType: 'TRANSFER',
    documentNumber: 'TRF-20261118-002',
    storeId: 'store-a',
    storeName: 'Kho Tổng A',
    targetStoreId: 'store-b',
    targetStoreName: 'Chi nhánh B',
    status: 'IN_TRANSIT',
    totalItems: 2,
    totalQuantity: 20,
    totalAmount: 1000000,
    createdByMembershipId: 'mem-001',
    createdAt: '2026-11-18T09:00:00Z',
  };

  const mockTransferDocUnrelated: UnifiedStockDocumentDto = {
    id: 'trf-003',
    documentType: 'TRANSFER',
    documentNumber: 'TRF-20261118-003',
    storeId: 'store-c',
    storeName: 'Chi nhánh C',
    targetStoreId: 'store-d',
    targetStoreName: 'Chi nhánh D',
    status: 'DRAFT',
    totalItems: 1,
    totalQuantity: 5,
    totalAmount: 200000,
    createdByMembershipId: 'mem-002',
    createdAt: '2026-11-18T10:00:00Z',
  };

  beforeEach(async () => {
    mockInventoryService = {
      getUnifiedDocuments: vi.fn(),
      getDocumentDetails: vi.fn(),
      dispatchStockTransfer: vi.fn(),
      receiveStockTransfer: vi.fn(),
      cancelStockTransfer: vi.fn(),
      getReceiptProducts: vi.fn().mockReturnValue(of([])),
      createStockTransfer: vi.fn(),
    };

    currentStoreIdSignal = signal<string | null>('store-a');
    isOwnerSignal = signal(false);
    isManagementSignal = signal(false);
    readySignal = signal(true);

    mockStoreContext = {
      currentStoreId: currentStoreIdSignal,
      stores: vi.fn().mockReturnValue([
        { storeId: 'store-a', storeName: 'Kho Tổng A' },
        { storeId: 'store-b', storeName: 'Chi nhánh B' },
        { storeId: 'store-c', storeName: 'Chi nhánh C' },
      ]),
    };

    mockAuthorization = {
      ready: readySignal,
      isOwner: isOwnerSignal,
      isManagement: isManagementSignal,
      can: vi.fn().mockReturnValue(true),
      canAtStore: vi.fn().mockReturnValue(true),
      hasStoreAccess: vi.fn().mockReturnValue(true),
    };

    mockInventoryService.getUnifiedDocuments.mockReturnValue(
      of({
        content: [mockTransferDocAtoB, mockTransferDocInTransit, mockTransferDocUnrelated],
        totalElements: 3,
      }),
    );

    await TestBed.configureTestingModule({
      imports: [StockTransferPage],
      providers: [
        provideRouter([]),
        { provide: InventoryManagementService, useValue: mockInventoryService },
        { provide: StoreContextService, useValue: mockStoreContext },
        { provide: AuthorizationFacade, useValue: mockAuthorization },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(StockTransferPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo thành công và tải danh sách phiếu chuyển kho', () => {
    expect(component).toBeTruthy();
    expect(mockInventoryService.getUnifiedDocuments).toHaveBeenCalled();
    expect(component.documents().length).toBe(3);
  });

  describe('Quyền tạo phiếu điều chuyển (CREATE)', () => {
    it('cho phép tạo phiếu khi có đúng capability STOCK_TRANSFER_MANAGEMENT tại chi nhánh hiện tại', () => {
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT && storeId === 'store-a';
      });

      const check = component.canCreateTransfer();
      expect(check.allowed).toBe(true);
    });

    it('chặn tạo phiếu khi chỉ có quyền gộp broad INVENTORY_TRANSFER (không cho phép fallback)', () => {
      mockAuthorization.canAtStore.mockImplementation((perm) => {
        return perm === 'INVENTORY_TRANSFER'; // Chỉ có quyền cũ, không có TRANSFER_MANAGEMENT
      });

      const check = component.canCreateTransfer();
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_MANAGEMENT');
    });

    it('chặn tạo phiếu khi nhân viên không có quyền tại chi nhánh hiện tại', () => {
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canCreateTransfer();
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_MANAGEMENT');
    });

    it('Chủ sở hữu (Owner) cũng phải tuân thủ quyền TRANSFER_MANAGEMENT tại chi nhánh làm việc', () => {
      isOwnerSignal.set(true);
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canCreateTransfer();
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_MANAGEMENT');

      mockAuthorization.canAtStore.mockReturnValue(true);
      const checkAllowed = component.canCreateTransfer();
      expect(checkAllowed.allowed).toBe(true);
    });
  });

  describe('Quyền xuất kho điều chuyển (DISPATCH)', () => {
    it('cho phép xuất kho khi actor đang ở chi nhánh xuất (store-a) và có quyền STOCK_TRANSFER_DISPATCH', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.STOCK.TRANSFER_DISPATCH && storeId === 'store-a';
      });

      const check = component.canDispatch(mockTransferDocAtoB);
      expect(check.allowed).toBe(true);
    });

    it('chặn xuất kho khi chỉ có quyền gộp broad INVENTORY_TRANSFER (không cho phép fallback)', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm) => {
        return perm === 'INVENTORY_TRANSFER';
      });

      const check = component.canDispatch(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_DISPATCH');
    });

    it('chặn xuất kho và giải thích cụ thể khi actor đang đứng ở chi nhánh đích (store-b)', () => {
      currentStoreIdSignal.set('store-b');

      const check = component.canDispatch(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('Chỉ có thể xuất hàng tại chi nhánh xuất');
      expect(check.reason).toContain('Kho Tổng A');
    });

    it('chặn xuất kho khi actor ở chi nhánh xuất nhưng thiếu quyền TRANSFER_DISPATCH', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canDispatch(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_DISPATCH');
    });

    it('chặn gọi API dispatch nếu không đủ điều kiện và hiển thị thông báo lỗi', () => {
      currentStoreIdSignal.set('store-b');

      component.dispatchTransfer(mockTransferDocAtoB);

      expect(mockInventoryService.dispatchStockTransfer).not.toHaveBeenCalled();
      expect(component.actionError()).toContain('Chỉ có thể xuất hàng tại chi nhánh xuất');
    });
  });

  describe('Quyền nhận hàng điều chuyển (RECEIVE)', () => {
    it('cho phép nhận hàng khi actor đang ở chi nhánh đích (store-b) và có quyền STOCK_TRANSFER_RECEIVING', () => {
      currentStoreIdSignal.set('store-b');
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.STOCK.TRANSFER_RECEIVING && storeId === 'store-b';
      });

      const check = component.canReceive(mockTransferDocInTransit);
      expect(check.allowed).toBe(true);
    });

    it('chặn nhận hàng khi chỉ có quyền INVENTORY_RECEIVE (nhập hàng NCC) hoặc INVENTORY_TRANSFER (không cho phép fallback)', () => {
      currentStoreIdSignal.set('store-b');
      mockAuthorization.canAtStore.mockImplementation((perm) => {
        return perm === 'INVENTORY_RECEIVE' || perm === 'INVENTORY_TRANSFER';
      });

      const check = component.canReceive(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_RECEIVING');
    });

    it('chặn nhận hàng và giải thích cụ thể khi actor đang đứng ở chi nhánh xuất (store-a)', () => {
      currentStoreIdSignal.set('store-a');

      const check = component.canReceive(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('Chỉ có thể nhận hàng tại chi nhánh đích');
      expect(check.reason).toContain('Chi nhánh B');
    });

    it('chặn nhận hàng khi actor ở chi nhánh đích nhưng thiếu quyền TRANSFER_RECEIVE', () => {
      currentStoreIdSignal.set('store-b');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canReceive(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_RECEIVING');
    });

    it('chặn gọi API receive nếu không đủ điều kiện và hiển thị thông báo lỗi', () => {
      currentStoreIdSignal.set('store-a');

      component.receiveTransfer(mockTransferDocInTransit);

      expect(mockInventoryService.receiveStockTransfer).not.toHaveBeenCalled();
      expect(component.actionError()).toContain('Chỉ có thể nhận hàng tại chi nhánh đích');
    });
  });

  describe('Quyền hủy phiếu nháp (CANCEL_DRAFT) và hủy đang chuyển (CANCEL_IN_TRANSIT)', () => {
    it('cho phép hủy phiếu nháp tại chi nhánh xuất khi có quyền STOCK_TRANSFER_MANAGEMENT', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT && storeId === 'store-a';
      });

      const check = component.canCancelDraft(mockTransferDocAtoB);
      expect(check.allowed).toBe(true);
    });

    it('chặn hủy phiếu nháp khi chỉ có quyền gộp broad INVENTORY_TRANSFER', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm) => perm === 'INVENTORY_TRANSFER');

      const check = component.canCancelDraft(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_MANAGEMENT');
    });

    it('chặn hủy phiếu nháp khi không ở chi nhánh xuất', () => {
      currentStoreIdSignal.set('store-b');

      const check = component.canCancelDraft(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('Chỉ có thể hủy phiếu nháp tại chi nhánh xuất');
    });

    it('cho phép hủy phiếu đang vận chuyển khi có capability STOCK_TRANSFER_REVERSAL tại kho xuất', () => {
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.STOCK.TRANSFER_REVERSAL && storeId === 'store-a';
      });

      const check = component.canCancelInTransit(mockTransferDocInTransit);
      expect(check.allowed).toBe(true);
    });

    it('chặn hủy phiếu đang vận chuyển khi chỉ có role label Quản lý (isManagement) mà không có capability backend', () => {
      isManagementSignal.set(true); // role label quản lý
      mockAuthorization.canAtStore.mockReturnValue(false); // backend chưa grant capability

      const check = component.canCancelInTransit(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('STOCK_TRANSFER_REVERSAL');
    });
  });

  describe('Lọc danh sách phiếu theo phân quyền Store (visibleDocuments)', () => {
    it('nhân viên tại store-a chỉ thấy các phiếu liên quan đến store-a khi có INVENTORY_OVERVIEW, không thấy phiếu unrelated', () => {
      isOwnerSignal.set(false);
      isManagementSignal.set(false);
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm) => perm === PERMISSIONS.INVENTORY.OVERVIEW);

      const visible = component.visibleDocuments();
      const docIds = visible.map((d) => d.id);

      expect(docIds).toContain('trf-001');
      expect(docIds).toContain('trf-002');
      expect(docIds).not.toContain('trf-003');
    });

    it('chặn xem phiếu nếu nhân viên chỉ có quyền mutation (TRANSFER_MANAGEMENT) mà thiếu INVENTORY_OVERVIEW', () => {
      isOwnerSignal.set(false);
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm) => perm === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT);
      component.documents.set([...component.documents()]);

      const visible = component.visibleDocuments();
      expect(visible.length).toBe(0);
    });

    it('Chủ sở hữu (Owner) chỉ nhìn thấy phiếu tại chi nhánh có quyền INVENTORY_OVERVIEW (không có bypass mù quáng)', () => {
      isOwnerSignal.set(true);
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
        return perm === PERMISSIONS.INVENTORY.OVERVIEW && (storeId === 'store-a' || storeId === undefined);
      });
      component.documents.set([...component.documents()]);

      const visible = component.visibleDocuments();
      expect(visible.length).toBe(2); // Chỉ 2 phiếu liên quan store-a, không có trf-003 ở store-c/store-d
    });
  });

  describe('Kiểm thử Owner không bypass quyền thao tác (Wave 1.0A)', () => {
    beforeEach(() => {
      isOwnerSignal.set(true);
    });

    it('chặn Owner xuất kho khi thiếu capability INVENTORY_TRANSFER_DISPATCH tại kho xuất', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canDispatch(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('INVENTORY_TRANSFER_DISPATCH');
    });

    it('chặn Owner nhận hàng khi thiếu capability INVENTORY_TRANSFER_RECEIVE tại kho nhận', () => {
      currentStoreIdSignal.set('store-b');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canReceive(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('INVENTORY_TRANSFER_RECEIVE');
    });

    it('chặn Owner hủy nháp khi thiếu capability INVENTORY_TRANSFER_CANCEL_DRAFT tại kho xuất', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canCancelDraft(mockTransferDocAtoB);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('INVENTORY_TRANSFER_CANCEL_DRAFT');
    });

    it('chặn Owner hủy đang chuyển khi thiếu capability INVENTORY_TRANSFER_CANCEL_IN_TRANSIT tại kho xuất', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(false);

      const check = component.canCancelInTransit(mockTransferDocInTransit);
      expect(check.allowed).toBe(false);
      expect(check.reason).toContain('INVENTORY_TRANSFER_CANCEL_IN_TRANSIT');
    });

    it('cho phép Owner thực hiện mọi thao tác khi backend thực sự cấp capability tương ứng', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(true);

      expect(component.canCreateTransfer().allowed).toBe(true);
      expect(component.canDispatch(mockTransferDocAtoB).allowed).toBe(true);
      expect(component.canCancelDraft(mockTransferDocAtoB).allowed).toBe(true);
      expect(component.canCancelInTransit(mockTransferDocInTransit).allowed).toBe(true);
    });
  });

  describe('Xử lý phản hồi API và HTTP 403', () => {
    it('thực hiện thao tác xuất kho thành công khi đủ điều kiện', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(true);
      mockInventoryService.dispatchStockTransfer.mockReturnValue(of({ status: 'IN_TRANSIT' }));

      component.dispatchTransfer(mockTransferDocAtoB);

      expect(mockInventoryService.dispatchStockTransfer).toHaveBeenCalledWith('trf-001');
      expect(component.actionMessage()).toContain('thành công');
    });

    it('xử lý lỗi khi thao tác xuất kho thất bại', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(true);
      mockInventoryService.dispatchStockTransfer.mockReturnValue(
        throwError(() => ({ error: { message: 'INSUFFICIENT_STOCK: Thiếu tồn kho xuất' } })),
      );

      component.dispatchTransfer(mockTransferDocAtoB);

      expect(component.actionError()).toContain('INSUFFICIENT_STOCK');
    });

    it('xử lý phản hồi 403 từ backend mà không làm biến dạng dữ liệu', () => {
      currentStoreIdSignal.set('store-a');
      mockAuthorization.canAtStore.mockReturnValue(true);
      mockInventoryService.dispatchStockTransfer.mockReturnValue(
        throwError(() => ({
          status: 403,
          error: { message: 'STOCK_TRANSFER_STORE_POLICY_UNVERIFIED' },
        })),
      );

      component.dispatchTransfer(mockTransferDocAtoB);

      expect(component.actionError()).toContain('STOCK_TRANSFER_STORE_POLICY_UNVERIFIED');
      expect(component.documents().length).toBe(3);
    });
  });
});
