import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ReactiveFormsModule } from '@angular/forms';
import { signal, WritableSignal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { PayOsConfigPage } from './payos-config.page';
import { PayOsConfigService } from '../../../../../../core/services/finance/payos-config.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { MessageService } from 'primeng/api';

describe('PayOsConfigPage (Truthfulness & Security)', () => {
  let component: PayOsConfigPage;
  let fixture: ComponentFixture<PayOsConfigPage>;
  let currentStoreIdSignal: WritableSignal<string | null>;
  let currentStoreNameSignal: WritableSignal<string>;
  let mockConfigService: {
    getConfig: ReturnType<typeof vi.fn>;
    saveConfig: ReturnType<typeof vi.fn>;
  };
  let mockStoreContext: {
    currentStoreId: WritableSignal<string | null>;
    currentStoreName: WritableSignal<string>;
  };
  let mockMessageService: {
    add: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    currentStoreIdSignal = signal<string | null>('store-01');
    currentStoreNameSignal = signal<string>('Chi nhánh Trung Tâm');
    mockConfigService = {
      getConfig: vi.fn(),
      saveConfig: vi.fn(),
    };
    mockStoreContext = {
      currentStoreId: currentStoreIdSignal,
      currentStoreName: currentStoreNameSignal,
    };
    mockMessageService = {
      add: vi.fn(),
    };

    mockConfigService.getConfig.mockReturnValue(
      of({
        storeId: 'store-01',
        bankCode: 'TECHCOMBANK',
        bankAccountNumberMasked: '**** **** 8888',
        payosStatus: 'VERIFIED',
      }),
    );

    await TestBed.configureTestingModule({
      imports: [PayOsConfigPage, ReactiveFormsModule],
      providers: [
        { provide: PayOsConfigService, useValue: mockConfigService },
        { provide: StoreContextService, useValue: mockStoreContext },
        { provide: MessageService, useValue: mockMessageService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(PayOsConfigPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create and fetch config on init when store is selected', () => {
    expect(component).toBeTruthy();
    expect(mockConfigService.getConfig).toHaveBeenCalledWith('store-01');
    expect(component.paymentSettings()?.payosStatus).toBe('VERIFIED');
    expect(component.serverError()).toBeNull();
  });

  it('should display permission denied when backend returns 403 Forbidden', () => {
    mockConfigService.getConfig.mockReturnValue(
      throwError(() => ({ status: 403, error: 'Forbidden' })),
    );

    component.fetchConfig();

    expect(component.accessDenied()).toBe(true);
    expect(component.serverError()).toContain('yêu cầu quyền FINANCE_BANK_VIEW');
  });

  it('should display server unavailable error when backend fails with 500', () => {
    mockConfigService.getConfig.mockReturnValue(
      throwError(() => ({ status: 500, error: 'Internal Error' })),
    );

    component.fetchConfig();

    expect(component.accessDenied()).toBe(false);
    expect(component.serverError()).toContain('Không thể xác minh cấu hình PayOS');
  });

  it('should not submit if form is invalid and mark controls as touched', () => {
    component.configForm.setValue({
      clientId: '',
      apiKey: '',
      checksumKey: '',
    });

    component.onSave();

    expect(mockConfigService.saveConfig).not.toHaveBeenCalled();
    expect(component.configForm.get('clientId')?.touched).toBe(true);
  });

  it('should clear sensitive keys (apiKey, checksumKey) after successful save', () => {
    component.configForm.setValue({
      clientId: 'my-client-id',
      apiKey: 'super-secret-api-key',
      checksumKey: 'super-secret-checksum',
    });

    mockConfigService.saveConfig.mockReturnValue(
      of({
        success: true,
        storeId: 'store-01',
        payosStatus: 'VERIFIED',
      }),
    );

    component.onSave();

    expect(mockConfigService.saveConfig).toHaveBeenCalledWith(
      {
        clientId: 'my-client-id',
        apiKey: 'super-secret-api-key',
        checksumKey: 'super-secret-checksum',
      },
      'store-01',
    );

    // Verify secret fields are wiped out from form for security
    expect(component.configForm.get('apiKey')?.value).toBe('');
    expect(component.configForm.get('checksumKey')?.value).toBe('');
    expect(component.configForm.get('clientId')?.value).toBe('my-client-id');
    expect(mockMessageService.add).toHaveBeenCalled();
  });

  it('should display webhookUrl only when provided by backend config and avoid unverified URLs', () => {
    // Không có webhookUrl từ backend
    expect(component.webhookUrl()).toBe('');

    // Backend cung cấp webhookUrl đáng tin cậy
    mockConfigService.getConfig.mockReturnValue(
      of({
        storeId: 'store-01',
        payosStatus: 'PENDING_VERIFICATION',
        webhookUrl: 'https://gateway.posadvance.vn/api/v1/payments/webhook',
      }),
    );
    component.fetchConfig();

    expect(component.webhookUrl()).toBe('https://gateway.posadvance.vn/api/v1/payments/webhook');
    expect(component.paymentSettings()?.payosStatus).toBe('PENDING_VERIFICATION');
  });

  it('should handle missing store context gracefully without making API calls', () => {
    currentStoreIdSignal.set(null);
    mockConfigService.getConfig.mockClear();

    component.fetchConfig();

    expect(mockConfigService.getConfig).not.toHaveBeenCalled();
    expect(component.serverError()).toContain('chọn cửa hàng');
  });
});
