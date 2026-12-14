import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { NgIcon } from '@ng-icons/core';
import { MessageService } from 'primeng/api';
import { catchError, finalize, of, switchMap } from 'rxjs';
import { MerchantWizard } from '../../../../shared/interfaces/merchant_wizard.interface';
import { StoreWizard } from '../../../../shared/interfaces/store_wizard.interface';
import { CookiesService } from '../../../../core/services/systems/cookies.service';
import { ApiService } from '../../../../core/services/systems/api.service';
import { StoreCreateComponent } from '../store_create/create-store.component';
import { MerchantSetupWizardService } from '../../../../core/services/merchants/merchant-setup-wizard.service';
import {
  GroupCapability,
  GroupSetupWizardRequest,
  GroupSetupWizardResponse,
} from '../../../../shared/interfaces/setup_wizard_request.interface';
import { SetupMerchantProfileWizardComponent } from '../setup_merchant_profile_wizard/setup-merchant-profile-wizard.component';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';

export type WizardErrorKind =
  | 'VALIDATION'
  | 'READINESS'
  | 'CONFLICT'
  | 'UNAUTHORIZED'
  | 'FORBIDDEN'
  | 'EMAIL_UNVERIFIED'
  | 'NETWORK_UNKNOWN'
  | 'GENERIC';

@Component({
  selector: 'app-final-wizard-component',
  templateUrl: 'final-wizard.component.html',
  imports: [NgIcon, FormsModule],
  standalone: true,
})
export class FinalWizardComponent implements OnInit {
  private readonly messageService = inject(MessageService);
  private readonly cookieService = inject(CookiesService);
  private readonly apiService = inject(ApiService);
  private readonly merchantSetupWizardService = inject(MerchantSetupWizardService);
  private readonly router = inject(Router);
  readonly wizardState = inject(SetupWizardStateService);
  private readonly authService = inject(AuthService);
  private readonly authorizationFacade = inject(AuthorizationFacade);

  activateCallback = input.required<Function>();
  setActiveView = input.required<Function>();

  readonly merchantDraft = signal<MerchantWizard | null>(null);
  readonly storeDraft = signal<StoreWizard | null>(null);
  readonly customizeStore = signal(false);
  readonly customStoreName = signal('');
  readonly customStorePhone = signal('');
  readonly customStoreType = signal('PHYSICAL_STORE');
  readonly openingDashboard = signal(false);

  readonly isSubmitting = signal(false);
  readonly isSyncingWorkspace = signal(false);
  readonly submissionError = signal<string | null>(null);
  readonly errorKind = signal<WizardErrorKind | null>(null);
  readonly setupResult = signal<GroupSetupWizardResponse | null>(null);
  readonly workspaceReadyToEnter = signal(false);

  readonly selectedCapabilities = computed<GroupCapability[]>(() =>
    Array.from(this.wizardState.selectedCapabilities()),
  );

  readonly capabilityLabels = computed(() => {
    const names: Record<GroupCapability, string> = {
      SALES: 'Bán hàng & Đơn hàng',
      INVENTORY: 'Quản lý kho',
      FINANCE: 'Thu chi & Dòng tiền',
    };
    return this.selectedCapabilities().map((c) => names[c] ?? c).join(', ');
  });

  readonly resolvedGroupName = computed(() => {
    const merchant = this.merchantDraft();
    return (
      this.wizardState.groupName().trim() ||
      merchant?.displayName?.trim() ||
      merchant?.legalName?.trim() ||
      ''
    );
  });

  readonly resolvedGroupTimeZone = computed(() => {
    const merchant = this.merchantDraft();
    return (
      this.wizardState.groupTimeZoneId().trim() ||
      merchant?.timeZoneId?.trim() ||
      'Asia/Ho_Chi_Minh'
    );
  });

  readonly merchantActivityCount = computed(() => this.wizardState.merchantActivityIds().size);
  readonly storeActivityCount = computed(() => this.wizardState.storeActivityIds().size);

  readonly effectiveStoreName = computed(
    () =>
      this.customStoreName().trim() ||
      this.storeDraft()?.storeName?.trim() ||
      this.merchantDraft()?.displayName?.trim() ||
      '',
  );

  readonly draftReady = computed(() => {
    const merchant = this.merchantDraft();
    return Boolean(
      this.resolvedGroupName() &&
        this.selectedCapabilities().length > 0 &&
        merchant?.displayName?.trim() &&
        merchant?.legalName?.trim() &&
        merchant?.representativeName?.trim() &&
        this.merchantActivityCount() > 0,
    );
  });

  ngOnInit(): void {
    // Chỉ tải bản nháp để người dùng rà soát Group -> Merchant -> Store trước khi chủ động bấm gửi.
    this.hydrateDrafts();
  }

  private hydrateDrafts(): void {
    let merchant = this.wizardState.merchantDraft();
    let store = this.wizardState.storeDraft();

    if (!merchant) {
      const merchantRaw = this.cookieService.getCookie(
        SetupMerchantProfileWizardComponent.merchant_profile_cookie,
      );
      if (merchantRaw?.trim()) {
        try {
          merchant = JSON.parse(merchantRaw) as MerchantWizard;
          this.wizardState.merchantDraft.set(merchant);
        } catch {
          merchant = null;
        }
      }
    }

    if (!store) {
      const storeRaw = this.cookieService.getCookie(StoreCreateComponent.merchant_store_cookie);
      if (storeRaw?.trim()) {
        try {
          store = JSON.parse(storeRaw) as StoreWizard;
          this.wizardState.storeDraft.set(store);
        } catch {
          store = null;
        }
      }
    }

    this.merchantDraft.set(merchant);
    this.storeDraft.set(store);
  }

  /** Chặn double-submit và chỉ gọi duy nhất endpoint canonical POST /api/v1/merchants/setup-wizard/group. */
  submitGroupSetup(): void {
    if (this.isSubmitting() || this.isSyncingWorkspace() || this.setupResult()) {
      return;
    }

    this.hydrateDrafts();
    this.submissionError.set(null);
    this.errorKind.set(null);

    const merchantProfile = this.merchantDraft();

    if (!merchantProfile) {
      this.submissionError.set(
        'Thông tin đơn vị kinh doanh chưa đầy đủ. Vui lòng quay lại Bước 2 để hoàn thiện.',
      );
      this.errorKind.set('VALIDATION');
      return;
    }

    const selected = this.selectedCapabilities();
    if (!selected.length) {
      this.submissionError.set('Cần chọn ít nhất một nhu cầu vận hành trước khi khởi tạo.');
      this.errorKind.set('READINESS');
      return;
    }

    const resolvedGroupName = this.resolvedGroupName();
    if (!resolvedGroupName) {
      this.submissionError.set('Thiếu tên hệ thống kinh doanh hoặc tên đơn vị kinh doanh.');
      this.errorKind.set('VALIDATION');
      return;
    }

    const merchantActivities = Array.from(this.wizardState.merchantActivityIds());
    if (!merchantActivities.length) {
      this.submissionError.set(
        'Cần chọn ít nhất một ngành nghề kinh doanh cho đơn vị của bạn.',
      );
      this.errorKind.set('VALIDATION');
      return;
    }

    const merchantPrimaryId = this.wizardState.merchantPrimaryActivityId() ?? merchantActivities[0];
    const customPhone = this.customStorePhone().trim();
    const customName = this.customStoreName().trim();
    const optionalStore: StoreWizard | null =
      this.customizeStore() && (customName || customPhone)
        ? {
            storeName: customName || merchantProfile.displayName,
            storeAddress: merchantProfile.legalAddress || '',
            storePhone: customPhone,
            storeType: this.customStoreType() || 'PHYSICAL_STORE',
          }
        : this.storeDraft();

    const storeActivities = Array.from(this.wizardState.storeActivityIds());
    const storePrimaryId = this.wizardState.storePrimaryActivityId() ?? storeActivities[0];

    const groupRequest: GroupSetupWizardRequest = {
      groupName: resolvedGroupName,
      groupTimeZoneId: this.resolvedGroupTimeZone(),
      selected,
      organization: {
        merchantProfile,
        store: optionalStore ?? null,
        businessActivities: merchantActivities.map((id) => ({
          activitiesId: id,
          isPrimary: id === merchantPrimaryId,
        })),
        storeBusinessActivities: storeActivities.length
          ? storeActivities.map((id) => ({
              activitiesId: id,
              isPrimary: id === storePrimaryId,
            }))
          : null,
        // Không gửi tài khoản ngân hàng giả khi chưa có MoneyAccount thật.
        bankAccountProfileRequest: null,
      },
    };

    const idempotencyKey = this.wizardState.resolveIdempotencyKey(groupRequest);
    this.isSubmitting.set(true);

    this.merchantSetupWizardService.registerGroup(groupRequest, idempotencyKey).subscribe({
      next: (response) => {
        this.isSubmitting.set(false);
        this.setupResult.set(response);
        this.wizardState.resetDraftKey();
        this.cookieService.deleteCookie(
          SetupMerchantProfileWizardComponent.merchant_profile_cookie,
        );
        this.cookieService.deleteCookie(StoreCreateComponent.merchant_store_cookie);

        this.messageService.add({
          severity: 'success',
          summary: 'Khởi tạo Group thành công',
          detail: 'Group, Doanh nghiệp và Cửa hàng đầu tiên đã được tạo thành công.',
        });

        this.refreshWorkspaceContext();
      },
      error: (error: HttpErrorResponse) => {
        this.isSubmitting.set(false);
        this.handleSetupError(error);
      },
    });
  }

  /**
   * Sau 201 Created: hủy request cũ, xóa cache quyền, tải lại GET /api/v1/me
   * và GET /api/v1/authorization/views để cập nhật WorkingContext và navigation theo Backend.
   */
  private refreshWorkspaceContext(): void {
    this.isSyncingWorkspace.set(true);
    this.authService.workspace.invalidateRequests();
    this.authorizationFacade.invalidate();
    this.authorizationFacade.context.reset();

    this.authService
      .verifySession()
      .pipe(
        switchMap(() =>
          this.apiService.get('/api/v1/authorization/views').pipe(catchError(() => of(null))),
        ),
        switchMap(() =>
          this.authService.activeMerchantId()
            ? this.authorizationFacade.refresh().pipe(catchError(() => of(null)))
            : of(null),
        ),
        catchError(() => of(null)),
      )
      .subscribe(() => {
        this.isSyncingWorkspace.set(false);
        this.workspaceReadyToEnter.set(true);
      });
  }

  enterWorkspace(): void {
    this.wizardState.currentStep.set(0);
    const status = this.authService.sessionStatus();
    if (status === 'GROUP_WORKSPACE_READY' && !this.authService.activeMerchantId()) {
      this.router.navigate(['/workspace-start']);
    } else if (this.authService.activeMerchantId()) {
      this.router.navigate(['/dashboard']);
    } else {
      this.router.navigate(['/workspace-start']);
    }
  }

  enterCreatedMerchant(): void {
    const created = this.setupResult();
    if (!created?.merchantId || this.openingDashboard()) {
      this.enterWorkspace();
      return;
    }
    this.openingDashboard.set(true);
    this.authorizationFacade
      .activateWorkspace(created.merchantId)
      .pipe(finalize(() => this.openingDashboard.set(false)))
      .subscribe({
        next: (snapshot) => {
          this.wizardState.currentStep.set(0);
          if (snapshot) {
            const target = this.authorizationFacade.landingRoute();
            void this.router.navigateByUrl(
              target && target !== '/forbidden' ? target : '/dashboard/overview',
            );
          } else {
            this.enterWorkspace();
          }
        },
        error: () => this.enterWorkspace(),
      });
  }

  private handleSetupError(error: HttpErrorResponse): void {
    const errRes = error?.error;
    const rawMessage: string =
      typeof errRes === 'object' && errRes !== null
        ? String(errRes.message || errRes.code || '')
        : '';

    // 401: Giữ nguyên bản nháp để người dùng đăng nhập lại và gửi tiếp an toàn.
    if (error?.status === 401) {
      this.submissionError.set(
        'Phiên đăng nhập đã hết hạn (401). Bản nháp của bạn vẫn được giữ nguyên — hãy đăng nhập lại để tiếp tục.',
      );
      this.errorKind.set('UNAUTHORIZED');
      return;
    }

    // 403: Giữ tách biệt với 401, không tự động redirect login vô hạn.
    if (error?.status === 403) {
      if (rawMessage === 'EMAIL_VERIFICATION_REQUIRED' || rawMessage === 'EMAIL_NOT_VERIFIED') {
        this.submissionError.set(
          'Tài khoản chưa xác minh email (403). Vui lòng xác minh email trước khi khởi tạo tổ chức.',
        );
        this.errorKind.set('EMAIL_UNVERIFIED');
      } else {
        this.submissionError.set(
          'Tài khoản hiện không có quyền khởi tạo không gian doanh nghiệp (403).',
        );
        this.errorKind.set('FORBIDDEN');
      }
      return;
    }

    // 409: Phân tách rạch ròi giữa xung đột Idempotency-Key và Readiness denial của capability.
    if (error?.status === 409) {
      const isIdempotencyConflict = rawMessage.includes('GROUP_SETUP_IDEMPOTENCY_CONFLICT');
      const isReadinessDenial =
        !isIdempotencyConflict &&
        (rawMessage.includes('GROUP_CAPABILITY_') ||
          rawMessage.includes('CAPABILITY') ||
          rawMessage.includes('MONEY_ACCOUNT') ||
          rawMessage.includes('GROUP_INACTIVE'));

      if (isIdempotencyConflict) {
        this.submissionError.set(
          'Xung đột khóa Idempotency (409 GROUP_SETUP_IDEMPOTENCY_CONFLICT): khóa gửi trước đó đã gắn với nội dung khác. Hãy tạo khóa bản nháp mới hoặc kiểm tra lại thông tin.',
        );
        this.errorKind.set('CONFLICT');
      } else if (isReadinessDenial) {
        this.submissionError.set(
          'Điều kiện sẵn sàng chức năng chưa đạt (409 Readiness Denial): ví dụ FINANCE yêu cầu MoneyAccount ACTIVE thực tế. Bản nháp vẫn được giữ nguyên — hãy quay lại Bước 1 để chỉ chọn SALES rồi thử lại.',
        );
        this.errorKind.set('READINESS');
      } else {
        this.submissionError.set(
          'Yêu cầu khởi tạo gặp xung đột trạng thái (409). Vui lòng kiểm tra lại cấu hình Group hoặc tạo khóa bản nháp mới.',
        );
        this.errorKind.set('CONFLICT');
      }
      return;
    }

    // 400 / VAL_001: Ánh xạ lỗi trường dữ liệu về đúng bước sớm nhất, bảo toàn draft.
    if (error?.status === 400 || (errRes && errRes.status === 'VAL_001' && errRes.details)) {
      if (errRes?.details && typeof errRes.details === 'object') {
        this.wizardState.setErrors(errRes.details);
        const stepFieldPrefix: Record<string, number> = {
          groupName: 0,
          groupTimeZoneId: 0,
          selected: 0,
          'organization.merchantProfile': 1,
          merchantProfile: 1,
          'organization.businessActivities': 1,
          businessActivities: 1,
          'organization.store': 2,
          store: 2,
          'organization.storeBusinessActivities': 1,
          storeBusinessActivities: 1,
        };
        let minStep = 2;
        Object.keys(errRes.details).forEach((key) => {
          for (const prefix in stepFieldPrefix) {
            if (key.startsWith(prefix) && stepFieldPrefix[prefix] < minStep) {
              minStep = stepFieldPrefix[prefix];
            }
          }
        });
        if (Object.keys(errRes.details).some((k) => k.includes('store.'))) {
          this.customizeStore.set(true);
        }
        if (minStep < 2) {
          this.wizardState.currentStep.set(minStep);
        }
      }
      this.submissionError.set(
        'Dữ liệu thiết lập chưa hợp lệ (400). Bản nháp được giữ nguyên — vui lòng kiểm tra các trường được đánh dấu.',
      );
      this.errorKind.set('VALIDATION');
      return;
    }

    // status 0 (mất mạng/timeout) hoặc 5xx: Unknown outcome -> giữ nguyên Idempotency-Key cho retry an toàn.
    if (error?.status === 0 || (error?.status ?? 0) >= 500) {
      this.submissionError.set(
        'Không nhận được phản hồi chắc chắn từ máy chủ (mất kết nối hoặc lỗi 5xx). Yêu cầu trước có thể đã được ghi nhận — bấm "Thử lại an toàn" sẽ giữ nguyên Idempotency-Key để không tạo trùng Group/Doanh nghiệp/Cửa hàng.',
      );
      this.errorKind.set('NETWORK_UNKNOWN');
      return;
    }

    this.submissionError.set(
      rawMessage || 'Không thể hoàn tất khởi tạo. Bản nháp vẫn được giữ nguyên để bạn thử lại.',
    );
    this.errorKind.set('GENERIC');
  }

  /** Retry giữ nguyên Idempotency-Key khi payload không đổi. */
  retrySameKey(): void {
    this.submitGroupSetup();
  }

  /** Tạo khóa nháp mới khi người dùng xác nhận sau xung đột 409 Idempotency Conflict. */
  retryWithNewDraftKey(): void {
    this.wizardState.regenerateDraftKey();
    this.submitGroupSetup();
  }

  goToLogin(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  goToVerifyEmail(): void {
    this.router.navigate(['/verify-email']);
  }

  editStep(step: number): void {
    if (!this.isSubmitting() && !this.isSyncingWorkspace()) {
      this.activateCallback()(step);
    }
  }
}
