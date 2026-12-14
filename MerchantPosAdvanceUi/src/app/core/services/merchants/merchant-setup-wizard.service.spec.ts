import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MerchantSetupWizardService } from './merchant-setup-wizard.service';
import { SetupWizardStateService } from './setup-wizard-state.service';
import { GroupSetupWizardRequest } from '../../../shared/interfaces/setup_wizard_request.interface';

describe('MerchantSetupWizardService & SetupWizardStateService (Group-first)', () => {
  let service: MerchantSetupWizardService;
  let state: SetupWizardStateService;
  let httpMock: HttpTestingController;

  const samplePayload = (
    groupName = 'Tap Doan QA',
    selected: GroupSetupWizardRequest['selected'] = ['SALES'],
  ): GroupSetupWizardRequest => ({
    groupName,
    groupTimeZoneId: 'Asia/Ho_Chi_Minh',
    selected,
    organization: {
      merchantProfile: {
        displayName: 'Cua Hang QA',
        legalName: 'Cong Ty QA',
        legalAddress: '123 Le Loi',
        representativeName: 'Nguyen Van A',
        timeZoneId: 'Asia/Ho_Chi_Minh',
      },
      store: {
        storeName: 'Chi nhanh 1',
        storeCode: 'STORE-01',
        storeAddress: '123 Le Loi',
        storePhone: '0901234567',
        storeType: 'PHYSICAL_STORE',
      },
      businessActivities: [{ activitiesId: 'act-1', isPrimary: true }],
      storeBusinessActivities: [{ activitiesId: 'act-1', isPrimary: true }],
      bankAccountProfileRequest: null,
    },
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(MerchantSetupWizardService);
    state = TestBed.inject(SetupWizardStateService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('defaults to SALES only and does not auto-select FINANCE', () => {
    expect(Array.from(state.selectedCapabilities())).toEqual(['SALES']);
  });

  it('reuses exact same UUID Idempotency-Key on retry with identical payload and rotates on modified payload', () => {
    const p1 = samplePayload('Group A');
    const key1 = state.resolveIdempotencyKey(p1);
    const key2 = state.resolveIdempotencyKey(samplePayload('Group A'));
    expect(key2).toBe(key1);
    expect(key1).toMatch(/^[0-9a-f-]{36}$/i);

    const key3 = state.resolveIdempotencyKey(samplePayload('Group B'));
    expect(key3).not.toBe(key1);
  });

  it('normalizes selected capability order when computing idempotency fingerprint', () => {
    const key1 = state.resolveIdempotencyKey(samplePayload('Group A', ['SALES', 'INVENTORY']));
    const key2 = state.resolveIdempotencyKey(samplePayload('Group A', ['INVENTORY', 'SALES']));
    expect(key2).toBe(key1);
  });

  it('resolves validation errors with or without organization. prefix', () => {
    state.setErrors({
      'organization.merchantProfile.displayName': 'Tên hiển thị không được để trống',
      'store.storeName': 'Tên cửa hàng không được để trống',
    });
    expect(state.getError('merchantProfile.displayName')).toBe('Tên hiển thị không được để trống');
    expect(state.getError('store.storeName')).toBe('Tên cửa hàng không được để trống');
    state.clearError('merchantProfile.displayName');
    expect(state.getError('merchantProfile.displayName')).toBeNull();
  });

  it('calls canonical POST /api/v1/merchants/setup-wizard/group with Idempotency-Key header', () => {
    const payload = samplePayload();
    const key = state.resolveIdempotencyKey(payload);
    let result: unknown;

    service.registerGroup(payload, key).subscribe((res) => (result = res));

    const req = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    expect(req.request.method).toBe('POST');
    expect(req.request.headers.get('Idempotency-Key')).toBe(key);
    expect(req.request.body).toEqual(payload);

    req.flush({
      groupId: 'g-1',
      merchantId: 'm-1',
      storeId: 's-1',
      workingId: 'w-1',
    });

    expect(result).toEqual({
      groupId: 'g-1',
      merchantId: 'm-1',
      storeId: 's-1',
      workingId: 'w-1',
    });
  });

  it('regenerates UUID key explicitly when requested after a 409 idempotency conflict', () => {
    const payload = samplePayload('Group A');
    const key1 = state.resolveIdempotencyKey(payload);
    state.regenerateDraftKey();
    const key2 = state.resolveIdempotencyKey(payload);
    expect(key2).not.toBe(key1);
  });
});
