import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal, WritableSignal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { StockTransferCreateModalComponent } from './stock-transfer-create-modal.component';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';
import { StockTransferResponse } from '../../../../../../shared/interfaces/inventory-management.interface';

describe('StockTransferCreateModalComponent (Validation & Fine-Grained Permissions)', () => {
  let component: StockTransferCreateModalComponent;
  let fixture: ComponentFixture<StockTransferCreateModalComponent>;
  let mockInventoryService: {
    getReceiptProducts: ReturnType<typeof vi.fn>;
    createStockTransfer: ReturnType<typeof vi.fn>;
  };
  let storesSignal: WritableSignal<any[]>;
  let isOwnerSignal: WritableSignal<boolean>;
  let mockStoreContext: {
    stores: WritableSignal<any[]>;
    currentStoreId: ReturnType<typeof vi.fn>;
  };
  let mockAuthorization: {
    ready: WritableSignal<boolean>;
    isOwner: WritableSignal<boolean>;
    isManagement: WritableSignal<boolean>;
    can: ReturnType<typeof vi.fn>;
    canAtStore: ReturnType<typeof vi.fn>;
    hasStoreAccess: ReturnType<typeof vi.fn>;
  };

  const mockProduct: StoreProductManagementItem = {
    productId: 'prod-001',
    merchantId: 'merch-01',
    storeId: 'store-a',
    name: 'Sản phẩm thử nghiệm A',
    sku: 'SKU-001',
    unitCode: 'ITEM',
    productStatus: 'ACTIVE',
    productScope: 'MERCHANT_WIDE',
    isAvailableAtStore: true,
    storeSettingStatus: 'DEFAULT_ENABLED',
    storeTrackingMode: 'STANDARD',
    stockStatus: 'IN_STOCK',
    isSellable: true,
  };

  beforeEach(async () => {
    mockInventoryService = {
      getReceiptProducts: vi.fn(),
      createStockTransfer: vi.fn(),
    };

    storesSignal = signal([
      { storeId: 'store-a', storeName: 'Kho Tổng A', storeAddress: '', storePhone: '', storeType: '', status: 'ACTIVE' },
      { storeId: 'store-b', storeName: 'Chi nhánh B', storeAddress: '', storePhone: '', storeType: '', status: 'ACTIVE' },
      { storeId: 'store-c', storeName: 'Chi nhánh C', storeAddress: '', storePhone: '', storeType: '', status: 'ACTIVE' },
    ]);
    isOwnerSignal = signal(false);

    mockStoreContext = {
      stores: storesSignal,
      currentStoreId: vi.fn().mockReturnValue('store-a'),
    };

    mockAuthorization = {
      ready: signal(true),
      isOwner: isOwnerSignal,
      isManagement: signal(false),
      can: vi.fn().mockReturnValue(true),
      canAtStore: vi.fn((code: string, storeId: string) => code === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT && storeId === 'store-a'),
      hasStoreAccess: vi.fn().mockReturnValue(true),
    };

    mockInventoryService.getReceiptProducts.mockReturnValue(of([mockProduct]));

    await TestBed.configureTestingModule({
      imports: [StockTransferCreateModalComponent],
      providers: [
        { provide: InventoryManagementService, useValue: mockInventoryService },
        { provide: StoreContextService, useValue: mockStoreContext },
        { provide: AuthorizationFacade, useValue: mockAuthorization },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(StockTransferCreateModalComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should initialize with an auto-generated transfer number', () => {
    expect(component).toBeTruthy();
    expect(component.transferNo()).toContain('TRF-');
  });

  it('should invalidate if fromStoreId equals toStoreId', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-a');
    expect(component.isValid()).toBe(false);
  });

  it('should invalidate if no items are selected', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-b');
    component.selectedItems.set([]);
    expect(component.isValid()).toBe(false);
  });

  it('should be valid when stores differ and at least one item has positive quantity and has permission', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-b');
    component.selectedItems.set([{ product: mockProduct, quantity: 5 }]);
    expect(component.isValid()).toBe(true);
  });

  it('sourceStores chỉ hiển thị các chi nhánh mà nhân viên có quyền STOCK_TRANSFER_MANAGEMENT', () => {
    mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
      return perm === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT && storeId === 'store-a';
    });
    // Kích hoạt cập nhật signal để computed re-evaluate
    storesSignal.set([...storesSignal()]);

    const sources = component.sourceStores();
    expect(sources.map((s) => s.storeId)).toEqual(['store-a']);
  });

  it('sourceStores loại trừ chi nhánh nếu nhân viên chỉ có quyền gộp broad INVENTORY_TRANSFER', () => {
    mockAuthorization.canAtStore.mockImplementation((perm) => {
      return perm === 'INVENTORY_TRANSFER'; // Chỉ có quyền cũ, không có STOCK_TRANSFER_MANAGEMENT
    });
    storesSignal.set([...storesSignal()]);

    const sources = component.sourceStores();
    expect(sources.length).toBe(0);
  });

  it('Chủ sở hữu (Owner) cũng phải tuân thủ quyền STOCK_TRANSFER_MANAGEMENT tại kho xuất, không có shortcut', () => {
    isOwnerSignal.set(true);
    // Khi backend chưa cấp quyền STOCK_TRANSFER_MANAGEMENT cho store nào
    mockAuthorization.canAtStore.mockReturnValue(false);
    storesSignal.set([...storesSignal()]);

    const sources = component.sourceStores();
    expect(sources.length).toBe(0);

    // A Store choice is not an action grant; only the selected authoritative Store may be used.
    mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
      return perm === PERMISSIONS.STOCK.TRANSFER_MANAGEMENT && storeId === 'store-a';
    });
    storesSignal.set([...storesSignal()]);

    const permittedSources = component.sourceStores();
    expect(permittedSources.map((s) => s.storeId)).toEqual(['store-a']);
  });

  it('chặn submit và hiển thị lỗi nếu nhân viên không có quyền tại kho xuất đã chọn', () => {
    component.fromStoreId.set('store-c');
    component.toStoreId.set('store-b');
    component.transferNo.set('TRF-TEST-002');
    component.selectedItems.set([{ product: mockProduct, quantity: 5 }]);

    mockAuthorization.canAtStore.mockImplementation((perm, storeId) => {
      return storeId === 'store-a'; // chỉ có quyền ở store-a, không có ở store-c
    });

    component.onSubmit();

    expect(mockInventoryService.createStockTransfer).not.toHaveBeenCalled();
    expect(component.isValid()).toBe(false);
  });

  it('should submit transfer and emit save event on success', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-b');
    component.transferNo.set('TRF-TEST-001');
    component.selectedItems.set([{ product: mockProduct, quantity: 10 }]);

    const mockResponse: StockTransferResponse = {
      id: 'trf-id-01',
      fromStoreId: 'store-a',
      toStoreId: 'store-b',
      transferNo: 'TRF-TEST-001',
      status: 'DRAFT',
      createdAt: new Date().toISOString(),
    };

    mockInventoryService.createStockTransfer.mockReturnValue(of(mockResponse));
    const saveSpy = vi.spyOn(component.save, 'emit');

    component.onSubmit();

    expect(mockInventoryService.createStockTransfer).toHaveBeenCalledWith({
      fromStoreId: 'store-a',
      toStoreId: 'store-b',
      transferNo: 'TRF-TEST-001',
      notes: undefined,
      items: [{ merchantProductId: 'prod-001', quantity: 10, notes: undefined }],
    });
    expect(saveSpy).toHaveBeenCalledWith(mockResponse);
  });

  it('should handle 409 conflict error when transfer number already exists', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-b');
    component.transferNo.set('TRF-DUPLICATE');
    component.selectedItems.set([{ product: mockProduct, quantity: 2 }]);

    mockInventoryService.createStockTransfer.mockReturnValue(
      throwError(() => ({ status: 409, error: 'Conflict' })),
    );

    component.onSubmit();

    expect(component.errorMessage()).toContain('đã tồn tại');
  });

  it('should display policy unverified guidance when staff is rejected with 403 STOCK_TRANSFER_STORE_POLICY_UNVERIFIED', () => {
    component.fromStoreId.set('store-a');
    component.toStoreId.set('store-b');
    component.transferNo.set('TRF-STAFF-001');
    component.selectedItems.set([{ product: mockProduct, quantity: 2 }]);

    mockInventoryService.createStockTransfer.mockReturnValue(
      throwError(() => ({
        status: 403,
        error: { message: 'STOCK_TRANSFER_STORE_POLICY_UNVERIFIED' },
      })),
    );

    component.onSubmit();

    expect(component.errorMessage()).toContain('Chính sách điều chuyển cho nhân viên chi nhánh đang chờ Chủ Merchant kích hoạt');
  });
});
