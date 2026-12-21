import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { Router, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { FinalWizardComponent } from './final-wizard.component';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { CookiesService } from '../../../../core/services/systems/cookies.service';

describe('FinalWizardComponent (Group-first Review, Idempotency & Error States)', () => {
  let httpMock: HttpTestingController;
  let state: SetupWizardStateService;

  const cookieStore = new Map<string, string>();
  const cookieStub = {
    getCookie: (k: string) => cookieStore.get(k) ?? '',
    setCookie: (k: string, v: string) => cookieStore.set(k, v),
    deleteCookie: (k: string) => cookieStore.delete(k),
  };

  function seedValidDraft(): void {
    state.groupName.set('Tap Doan Demo');
    state.groupTimeZoneId.set('Asia/Ho_Chi_Minh');
    state.selectedCapabilities.set(new Set(['SALES']));
    state.merchantDraft.set({
      displayName: 'Doanh Nghiep Demo',
      legalName: 'Cong Ty TNHH Demo',
      legalAddress: '123 Nguyen Hue',
      representativeName: 'Tran Van B',
      timeZoneId: 'Asia/Ho_Chi_Minh',
    });
    state.storeDraft.set({
      storeName: 'Chi nhanh 01',
      storeCode: 'STORE-01',
      storeAddress: '123 Nguyen Hue',
      storePhone: '0901234567',
      storeType: 'PHYSICAL_STORE',
    });
    state.merchantActivityIds.set(new Set(['act-1']));
    state.merchantPrimaryActivityId.set('act-1');
    state.storeActivityIds.set(new Set(['act-1']));
    state.storePrimaryActivityId.set('act-1');
  }

  function createComponent(): FinalWizardComponent {
    const fixture = TestBed.createComponent(FinalWizardComponent);
    fixture.componentRef.setInput('activateCallback', () => {});
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  beforeEach(async () => {
    cookieStore.clear();
    await TestBed.configureTestingModule({
      imports: [FinalWizardComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        MessageService,
        { provide: CookiesService, useValue: cookieStub },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    state = TestBed.inject(SetupWizardStateService);
    TestBed.inject(AuthService).sessionStatus.set('SETUP_AVAILABLE');
    seedValidDraft();
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('does not auto-submit on init and waits for explicit user confirmation', () => {
    const comp = createComponent();
    expect(comp.draftReady()).toBe(true);
    expect(comp.isSubmitting()).toBe(false);
    httpMock.expectNone('/api/v1/merchants/setup-wizard/group');
  });

  it('refuses starting a setup for an account with an invitation or existing workspace', () => {
    const comp = createComponent();
    const auth = TestBed.inject(AuthService);
    for (const status of ['INVITATION_PENDING', 'WORKSPACE_READY', 'GROUP_WORKSPACE_READY'] as const) {
      auth.sessionStatus.set(status);
      comp.submitGroupSetup();
    }
    httpMock.expectNone('/api/v1/merchants/setup-wizard/group');
  });

  it('sends only setup fields and hands off the confirmed Store and tax Merchant separately', () => {
    const comp = createComponent();
    state.taxSupportRequested.set(true);
    comp.submitGroupSetup();
    const req = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    expect(req.request.body.taxSupportRequested).toBeUndefined();
    req.flush({groupId: 'g', merchantId: 'm', storeId: 's', workingId: 'w'});
    httpMock.expectOne('/api/v1/me').flush({sessionStatus: 'GROUP_WORKSPACE_READY', groupId: 'g', groupName: 'QA', hasMerchant: false, workspaces: []});
    httpMock.expectOne('/api/v1/authorization/views').flush({views: []});
    const facade = TestBed.inject(AuthorizationFacade);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(false);
    vi.spyOn(facade, 'canAccess').mockReturnValue(true);
    vi.spyOn(facade, 'landingRoute').mockReturnValue('/dashboard/workspace');
    const activate = vi.spyOn(facade, 'activateWorkspace');
    activate.mockReturnValueOnce(of({workingContext: {contextType: 'STORE', merchantId: 'm', storeId: 's'}} as never));
    comp.enterCreatedStore();
    expect(activate).toHaveBeenNthCalledWith(1, 'm', 's');
    expect(navigate).toHaveBeenCalledWith('/dashboard/workspace');
    activate.mockReturnValueOnce(of({workingContext: {contextType: 'MERCHANT', merchantId: 'm'}} as never));
    comp.enterTaxSetup();
    expect(activate).toHaveBeenNthCalledWith(2, 'm', undefined);
    expect(navigate).toHaveBeenCalledWith('/dashboard/tax-profiles');
  });

  it('reports a workspace sync failure; retry checks the session but does not create again', () => {
    const comp = createComponent();
    comp.submitGroupSetup();
    httpMock.expectOne('/api/v1/merchants/setup-wizard/group').flush({groupId: 'g', merchantId: 'm', storeId: 's'});
    httpMock.expectOne('/api/v1/me').flush({sessionStatus: 'SETUP_AVAILABLE', hasMerchant: false, workspaces: []});
    expect(comp.workspaceReadyToEnter()).toBe(false);
    expect(comp.workspaceError()).toContain('Đã khởi tạo thành công');
    comp.submitGroupSetup();
    comp.refreshWorkspaceContext();
    httpMock.expectNone('/api/v1/merchants/setup-wizard/group');
    httpMock.expectOne('/api/v1/me').flush({sessionStatus: 'GROUP_WORKSPACE_READY', groupId: 'g', groupName: 'QA', hasMerchant: false, workspaces: []});
    httpMock.expectOne('/api/v1/authorization/views').flush({views: []});
    expect(comp.workspaceReadyToEnter()).toBe(true);
  });

  it('prevents double-submit while an in-flight request is pending', () => {
    const comp = createComponent();
    comp.submitGroupSetup();
    comp.submitGroupSetup();

    const req = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    expect(req.request.method).toBe('POST');
    expect(req.request.body.organization.bankAccountProfileRequest).toBeNull();
    req.flush({
      groupId: 'grp-1',
      merchantId: 'mer-1',
      storeId: 'str-1',
      workingId: 'wrk-1',
    });

    // Post-setup refresh calls /api/v1/me then /api/v1/authorization/views
    const meReq = httpMock.expectOne('/api/v1/me');
    meReq.flush({
      sessionStatus: 'GROUP_WORKSPACE_READY',
      groupId: 'grp-1',
      groupName: 'Tap Doan Demo',
      hasMerchant: false,
      workspaces: [],
    });
    const viewsReq = httpMock.expectOne('/api/v1/authorization/views');
    viewsReq.flush({ views: [] });

    expect(comp.setupResult()).toEqual({
      groupId: 'grp-1',
      merchantId: 'mer-1',
      storeId: 'str-1',
      workingId: 'wrk-1',
    });
  });

  it('distinguishes 409 readiness denial from 409 idempotency conflict and preserves draft', () => {
    const comp = createComponent();
    comp.submitGroupSetup();

    const req1 = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    req1.flush({ message: 'GROUP_CAPABILITY_NOT_READY' }, { status: 409, statusText: 'Conflict' });
    expect(comp.errorKind()).toBe('READINESS');
    expect(comp.merchantDraft()?.displayName).toBe('Doanh Nghiep Demo');

    comp.submitGroupSetup();
    const req2 = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    req2.flush(
      { message: 'GROUP_SETUP_IDEMPOTENCY_CONFLICT' },
      { status: 409, statusText: 'Conflict' },
    );
    expect(comp.errorKind()).toBe('CONFLICT');
  });

  it('keeps exact same Idempotency-Key when retrying after 500/network unknown outcome', () => {
    const comp = createComponent();
    comp.submitGroupSetup();

    const req1 = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    const firstKey = req1.request.headers.get('Idempotency-Key');
    const firstBody = structuredClone(req1.request.body);
    req1.flush({ message: 'Server error' }, { status: 500, statusText: 'Internal Server Error' });

    expect(comp.errorKind()).toBe('NETWORK_UNKNOWN');

    state.groupName.set('Changed after ambiguous outcome');
    comp.retrySameKey();
    const req2 = httpMock.expectOne('/api/v1/merchants/setup-wizard/group');
    expect(req2.request.headers.get('Idempotency-Key')).toBe(firstKey);
    expect(req2.request.body).toEqual(firstBody);
    req2.flush({ message: 'FORBIDDEN' }, { status: 403, statusText: 'Forbidden' });
    expect(comp.errorKind()).toBe('FORBIDDEN');
  });
});
