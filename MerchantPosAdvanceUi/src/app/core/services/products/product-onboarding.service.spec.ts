import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of } from 'rxjs';
import { ProductOnboardingService } from './product-onboarding.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { OnboardingStatusResponse, TemplateWithPriceResponse } from '../../models/product-onboarding.model';

describe('ProductOnboardingService', () => {
  let service: ProductOnboardingService;
  let apiServiceMock: { get: any; post: any };
  let loggerMock: { error: any; warn: any; info: any };

  const mockStatus: OnboardingStatusResponse = {
    merchantId: 'mer-1',
    onboardingStatus: 'NOT_STARTED',
    experienceType: 'SETUP_PRODUCT',
    totalProductCount: 0,
    manualProductCount: 0,
    adoptedTemplateCount: 0,
    canAdoptMoreTemplates: true,
  };

  beforeEach(() => {
    apiServiceMock = {
      get: vi.fn(),
      post: vi.fn(),
    };
    loggerMock = {
      error: vi.fn(),
      warn: vi.fn(),
      info: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        ProductOnboardingService,
        { provide: ApiService, useValue: apiServiceMock },
        { provide: NGXLogger, useValue: loggerMock },
      ],
    });

    service = TestBed.inject(ProductOnboardingService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('getStatus should fetch and set onboarding status', async () => {
    apiServiceMock.get.mockReturnValue(of({ success: true, data: mockStatus }));

    const res = await firstValueFrom(service.getStatus());
    expect(res).toEqual(mockStatus);
    expect(service.status()).toEqual(mockStatus);
    expect(service.isLoading()).toBe(false);
  });

  it('skipOnboarding should update status to SKIPPED', async () => {
    const skippedStatus: OnboardingStatusResponse = {
      ...mockStatus,
      onboardingStatus: 'SKIPPED',
      experienceType: 'NO_PRODUCT',
    };
    apiServiceMock.post.mockReturnValue(of({ success: true, data: skippedStatus }));

    const res = await firstValueFrom(service.skipOnboarding());
    expect(res?.onboardingStatus).toBe('SKIPPED');
    expect(res?.experienceType).toBe('NO_PRODUCT');
    expect(service.status()?.onboardingStatus).toBe('SKIPPED');
  });

  it('fetchSuggestedTemplates should extract array and update signal', async () => {
    const mockTemplates: TemplateWithPriceResponse[] = [
      {
        templateId: 'tpl-1',
        templateCode: 'CODE-1',
        name: 'Trà tắc',
        categoryId: 'cat-1',
        categoryName: 'Đồ uống',
        status: 'PUBLISHED',
        hasSystemPrice: true,
        systemBaseSalePrice: 15000,
        currencyCode: 'VND',
        systemPriceVersion: 1,
        eligibleForOneClick: true,
      },
    ];

    apiServiceMock.get.mockReturnValue(
      of({ success: true, data: { content: mockTemplates, totalElements: 1 } }),
    );

    const items = await firstValueFrom(service.fetchSuggestedTemplates());
    expect(items.length).toBe(1);
    expect(service.templates().length).toBe(1);
    expect(service.templates()[0].name).toBe('Trà tắc');
  });

  it('adoptTemplates should send payload and update status on success', async () => {
    const mockResponse = {
      createdCount: 1,
      priceInitializedCount: 1,
      onboardingStatus: 'COMPLETED' as const,
      experienceType: 'CREATED_PRODUCT' as const,
      products: [],
      message: 'Thành công',
    };

    apiServiceMock.post.mockReturnValue(of({ success: true, data: mockResponse }));

    const res = await firstValueFrom(
      service.adoptTemplates({
        items: [
          {
            clientItemId: 'item-1',
            templateId: 'tpl-1',
            priceMode: 'COPY_SYSTEM_PRICE',
          },
        ],
      }),
    );

    expect(res.createdCount).toBe(1);
    expect(res.onboardingStatus).toBe('COMPLETED');
  });
});
