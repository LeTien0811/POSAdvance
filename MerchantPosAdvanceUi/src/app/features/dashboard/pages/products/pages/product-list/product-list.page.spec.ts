import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { ProductListPage } from './product-list.page';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { ProductManagementQueryService } from '../../../../../../core/services/products/product-management-query.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ProductService } from '../../../../../../core/services/products/products.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { ProductOnboardingService } from '../../../../../../core/services/products/product-onboarding.service';

describe('ProductListPage', () => {
  let fixture: ComponentFixture<ProductListPage>;
  let component: ProductListPage;
  let queryServiceMock: any;
  let onboardingServiceMock: any;
  let messageServiceMock: any;

  beforeEach(async () => {
    queryServiceMock = {
      totalRecords: signal(0),
      merchantProducts: signal([]),
      storeProducts: signal([]),
      matrixProducts: signal([]),
      isLoading: signal(false),
      errorMessage: signal(null),
      clear: vi.fn(),
      getMerchantProducts: vi.fn().mockReturnValue(of([])),
      getStoreEffectiveProducts: vi.fn().mockReturnValue(of([])),
      getProductMatrix: vi.fn().mockReturnValue(of([])),
    };
    onboardingServiceMock = {
      isBackendImplemented: signal(false),
      status: signal(null),
      templates: signal([]),
      isLoading: signal(false),
      isSubmitting: signal(false),
      totalTemplates: signal(0),
      getStatus: vi.fn().mockReturnValue(of(null)),
      skipOnboarding: vi.fn().mockReturnValue(of(null)),
      fetchSuggestedTemplates: vi.fn(),
      adoptTemplates: vi.fn(),
    };
    messageServiceMock = { add: vi.fn() };

    await TestBed.configureTestingModule({
      imports: [ProductListPage],
      providers: [
        {
          provide: AuthorizationFacade,
          useValue: {
            ready: signal(true),
            can: () => true,
            canAccess: () => true,
            isOwner: () => true,
          },
        },
        { provide: ProductManagementQueryService, useValue: queryServiceMock },
        {
          provide: StoreContextService,
          useValue: {
            currentStoreId: signal(null),
            stores: signal([]),
            setCurrentStore: vi.fn(),
            selectMerchantScope: vi.fn(),
          },
        },
        { provide: ProductService, useValue: { createProduct: vi.fn(), updateProduct: vi.fn(), deleteProduct: vi.fn() } },
        { provide: CategoryService, useValue: { categories: signal([]), fetchCategories: vi.fn(), clear: vi.fn() } },
        { provide: ProductOnboardingService, useValue: onboardingServiceMock },
        { provide: MessageService, useValue: messageServiceMock },
      ],
    })
      .overrideComponent(ProductListPage, { set: { template: '<div></div>' } })
      .compileComponents();

    fixture = TestBed.createComponent(ProductListPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should load canonical merchant products and never call dead product-onboarding/status', () => {
    expect(queryServiceMock.getMerchantProducts).toHaveBeenCalled();
    expect(onboardingServiceMock.getStatus).not.toHaveBeenCalled();
    expect(component.isOnboardingModalOpen()).toBe(false);
  });

  it('should keep template library and skip onboarding disabled when backend endpoint is unimplemented', () => {
    component.openTemplateLibrary();
    expect(component.isTemplateLibraryModalOpen()).toBe(false);
    expect(onboardingServiceMock.fetchSuggestedTemplates).not.toHaveBeenCalled();
    expect(messageServiceMock.add).toHaveBeenCalled();

    component.onSkipOnboarding();
    expect(onboardingServiceMock.skipOnboarding).not.toHaveBeenCalled();

    component.onUseTemplateFromOnboarding();
    expect(component.isTemplateLibraryModalOpen()).toBe(false);
    expect(component.isAddModalOpen()).toBe(true);
  });

  it('does not claim onboarding was skipped when the supported endpoint returns no confirmed status', () => {
    onboardingServiceMock.isBackendImplemented.set(true);
    component.isOnboardingModalOpen.set(true);
    component.onSkipOnboarding();
    expect(onboardingServiceMock.skipOnboarding).toHaveBeenCalledTimes(1);
    expect(component.isOnboardingModalOpen()).toBe(true);
    expect(messageServiceMock.add).toHaveBeenCalledWith(expect.objectContaining({severity:'warn'}));
  });
});
