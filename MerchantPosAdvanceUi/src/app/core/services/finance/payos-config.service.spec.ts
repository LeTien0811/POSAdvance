import { TestBed } from '@angular/core/testing';
import { of, throwError, firstValueFrom } from 'rxjs';
import { PayOsConfigService } from './payos-config.service';
import { ApiService } from '../systems/api.service';
import { StoreContextService } from '../merchants/store-context.service';

describe('PayOsConfigService (Truthfulness)', () => {
  let service: PayOsConfigService;
  let mockApiService: {
    get: ReturnType<typeof vi.fn>;
    post: ReturnType<typeof vi.fn>;
  };
  let mockStoreContext: {
    currentStoreId: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
    };
    mockStoreContext = {
      currentStoreId: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        PayOsConfigService,
        { provide: ApiService, useValue: mockApiService },
        { provide: StoreContextService, useValue: mockStoreContext },
      ],
    });

    service = TestBed.inject(PayOsConfigService);
  });

  it('should throw NO_STORE_SELECTED if storeId is not set', async () => {
    mockStoreContext.currentStoreId.mockReturnValue(null);

    await expect(firstValueFrom(service.getConfig())).rejects.toThrow('NO_STORE_SELECTED');
  });

  it('should return real payment settings when backend succeeds', async () => {
    mockStoreContext.currentStoreId.mockReturnValue('store-123');
    mockApiService.get.mockReturnValue(
      of({
        storeId: 'store-123',
        bankCode: 'MB',
        bankAccountNumberMasked: '**** **** 1234',
        payosStatus: 'VERIFIED',
      }),
    );

    const res = await firstValueFrom(service.getConfig());
    expect(res.storeId).toBe('store-123');
    expect(res.bankCode).toBe('MB');
    expect(res.payosStatus).toBe('VERIFIED');
    expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/finances/payment-settings/store-123');
  });

  it('should NOT disguise HTTP 403 Forbidden as UNLINKED mock', async () => {
    mockStoreContext.currentStoreId.mockReturnValue('store-123');
    mockApiService.get.mockReturnValue(throwError(() => ({ status: 403, error: 'Forbidden' })));

    await expect(firstValueFrom(service.getConfig())).rejects.toEqual({
      status: 403,
      error: 'Forbidden',
    });
  });

  it('should NOT disguise HTTP 500 / timeout as mock config', async () => {
    mockStoreContext.currentStoreId.mockReturnValue('store-123');
    mockApiService.get.mockReturnValue(
      throwError(() => ({ status: 500, error: 'Internal Server Error' })),
    );

    await expect(firstValueFrom(service.getConfig())).rejects.toEqual({
      status: 500,
      error: 'Internal Server Error',
    });
  });

  it('should post credentials to backend without fallback to default-store', async () => {
    mockStoreContext.currentStoreId.mockReturnValue('store-456');
    mockApiService.post.mockReturnValue(
      of({
        success: true,
        storeId: 'store-456',
        payosStatus: 'VERIFIED',
      }),
    );

    const res = await firstValueFrom(
      service.saveConfig({
        clientId: 'client-abc',
        apiKey: 'key-xyz',
        checksumKey: 'cs-123',
      }),
    );

    expect(res.success).toBe(true);
    expect(res.payosStatus).toBe('VERIFIED');
    expect(mockApiService.post).toHaveBeenCalledWith('/api/v1/admin/payos/store-456', {
      payosClientId: 'client-abc',
      payosApiKey: 'key-xyz',
      payosChecksumKey: 'cs-123',
    });
  });

  it('should propagate 400 Invalid Credentials error on save', async () => {
    mockStoreContext.currentStoreId.mockReturnValue('store-456');
    mockApiService.post.mockReturnValue(
      throwError(() => ({ status: 400, error: 'Thông tin xác thực PayOS không hợp lệ' })),
    );

    await expect(
      firstValueFrom(
        service.saveConfig({
          clientId: 'bad-client',
          apiKey: 'bad-key',
          checksumKey: 'bad-cs',
        }),
      ),
    ).rejects.toEqual({ status: 400, error: 'Thông tin xác thực PayOS không hợp lệ' });
  });
});
