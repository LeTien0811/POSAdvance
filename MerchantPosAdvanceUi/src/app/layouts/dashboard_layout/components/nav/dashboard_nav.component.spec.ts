import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { presentationAuthorization } from '../../../../core/authorization/authorization.test-fixture';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { signal } from '@angular/core';
import { provideIcons } from '@ng-icons/core';
import { APP_ICONS } from '../../../../app.icons';
import { DashboardNavComponent } from './dashboard_nav.component';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';

describe('DashboardNavComponent - Global System Search & Command Palette', () => {
  let component: DashboardNavComponent;
  let fixture: ComponentFixture<DashboardNavComponent>;
  let router: Router;

  const mockAuthService = {
    merchantChoices: signal([]), activeMerchantId: signal('merchant'), selectMerchant: vi.fn(),
    pendingInvitations: signal([]),
    memberName: 'Trần Văn Quản Lý',
    memberNameFirstChar: 'T',
    logout: vi.fn(),
  };

  const mockStoreContext = {
    canSwitchStore: signal(true),
    merchantViewAllowed: signal(true),
    currentStoreName: signal('Chi nhánh Quận 1'),
    stores: signal([
      { storeId: 'store-1', storeName: 'Chi nhánh Quận 1', status: 'ACTIVE' },
      { storeId: 'store-2', storeName: 'Chi nhánh Thủ Đức', status: 'ACTIVE' },
    ]),
    currentStoreId: signal('store-1'),
    isMerchantScope: signal(false),
    isStoreSelected: signal(true),
    scopeNotice: signal('Đang truy vấn theo cửa hàng: Chi nhánh Quận 1'),
    setCurrentStore: vi.fn(),
    selectMerchantScope: vi.fn(),
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DashboardNavComponent],
      providers: [
        { provide: AuthorizationFacade, useValue: presentationAuthorization },
        provideRouter([]),
        provideIcons(APP_ICONS),
        { provide: AuthService, useValue: mockAuthService },
        { provide: StoreContextService, useValue: mockStoreContext },
      ],
    }).compileComponents();

    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockImplementation(() => Promise.resolve(true));

    fixture = TestBed.createComponent(DashboardNavComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('nên khởi tạo component thành công', () => {
    expect(component).toBeTruthy();
    expect(component.showSearchModal()).toBe(false);
  });

  it('openSearch() nên mở search modal và đặt lại các trạng thái tìm kiếm mặc định', () => {
    component.searchQuery.set('test');
    component.selectedTab.set('ORDERS');
    component.selectedIndex.set(3);

    component.openSearch();

    expect(component.showSearchModal()).toBe(true);
    expect(component.searchQuery()).toBe('');
    expect(component.selectedTab()).toBe('ALL');
    expect(component.selectedIndex()).toBe(0);
  });

  it('nên lọc chính xác khi tìm kiếm tiếng Việt không dấu và có dấu', () => {
    component.openSearch();

    // Tìm "don" không dấu -> Phải match "Đơn Hàng"
    component.onSearchChange('don');
    const results = component.filteredCommands();
    expect(results.length).toBeGreaterThan(0);
    const hasOrder = results.some((r) => r.title.includes('Đơn Hàng') || r.category.includes('Đơn Hàng'));
    expect(hasOrder).toBe(true);

    // Tìm "kho hang" -> Phải match "Kho Hàng"
    component.onSearchChange('kho hang');
    const inventoryResults = component.filteredCommands();
    expect(inventoryResults.length).toBeGreaterThan(0);
    const hasInventory = inventoryResults.some((r) => r.category.includes('Kho Hàng'));
    expect(hasInventory).toBe(true);
  });

  it('nên lọc theo danh mục khi chọn tab (category tabs)', () => {
    component.openSearch();

    // Chọn tab SẢN PHẨM
    component.setFilterTab('PRODUCTS');
    const productResults = component.filteredCommands();
    expect(productResults.length).toBeGreaterThan(0);
    productResults.forEach((cmd) => {
      const match =
        cmd.category === 'Sản phẩm' ||
        cmd.route.includes('/products/categories') ||
        cmd.route.includes('/products/list') ||
        cmd.route.includes('/products/templates');
      expect(match).toBe(true);
    });

    // Chọn tab CÀI ĐẶT
    component.setFilterTab('SETTINGS');
    const settingsResults = component.filteredCommands();
    expect(settingsResults.length).toBeGreaterThanOrEqual(1);
    settingsResults.forEach((cmd) => {
      expect(cmd.category).toBe('Cài đặt hồ sơ doanh nghiệp');
    });
  });

  it('handleKeyboardShortcut nên điều hướng danh sách bằng phím ArrowDown, ArrowUp và chọn bằng Enter', () => {
    component.openSearch();
    const total = component.filteredCommands().length;
    expect(total).toBeGreaterThan(1);

    // ArrowDown
    const downEvent = new KeyboardEvent('keydown', { key: 'ArrowDown' });
    component.handleKeyboardShortcut(downEvent);
    expect(component.selectedIndex()).toBe(1);

    // ArrowUp
    const upEvent = new KeyboardEvent('keydown', { key: 'ArrowUp' });
    component.handleKeyboardShortcut(upEvent);
    expect(component.selectedIndex()).toBe(0);

    // Enter
    const selectedItem = component.filteredCommands()[0];
    const enterEvent = new KeyboardEvent('keydown', { key: 'Enter' });
    component.handleKeyboardShortcut(enterEvent);

    expect(router.navigate).toHaveBeenCalledWith([selectedItem.route]);
    expect(component.showSearchModal()).toBe(false);
  });

  it('phím Escape nên đóng search modal', () => {
    component.openSearch();
    expect(component.showSearchModal()).toBe(true);

    const escEvent = new KeyboardEvent('keydown', { key: 'Escape' });
    component.handleKeyboardShortcut(escEvent);

    expect(component.showSearchModal()).toBe(false);
  });

  it('Ctrl + K nên mở và đóng toggle search modal', () => {
    expect(component.showSearchModal()).toBe(false);

    const ctrlKEvent = new KeyboardEvent('keydown', { key: 'k', ctrlKey: true });
    component.handleKeyboardShortcut(ctrlKEvent);
    expect(component.showSearchModal()).toBe(true);

    component.handleKeyboardShortcut(ctrlKEvent);
    expect(component.showSearchModal()).toBe(false);
  });

  it('onSelectMerchantScope nên gọi storeContext.selectMerchantScope và đóng dropdown', () => {
    component.showStoreDropdown.set(true);
    component.onSelectMerchantScope();

    expect(mockStoreContext.selectMerchantScope).toHaveBeenCalled();
    expect(component.showStoreDropdown()).toBe(false);
  });
});

