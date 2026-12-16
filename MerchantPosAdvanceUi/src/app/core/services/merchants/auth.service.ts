import {
  MembershipDomain,
  WorkspaceRequestContext,
} from './workspace-request-context.service';
import { Injectable, signal, computed, inject } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { Observable, of, throwError } from 'rxjs';
import { catchError, map, finalize, shareReplay, defaultIfEmpty } from 'rxjs/operators';
import { AuthState } from '../../../shared/interfaces/auth.interface';

export interface MemberProfile {
  username?: string;
  email?: string;
}

export interface MerchantWorkspace {
  merchantId: string;
  displayName: string;
  membershipId: string;
  membershipType: string;
  membershipDomain?: MembershipDomain | null;
  storeId?: string | null;
}

export interface WorkspaceSelector {
  merchantId: string;
  membershipId?: string | null;
  membershipDomain?: MembershipDomain | null;
  storeId?: string | null;
}

export interface Stores {
  storeId: String;
  storeName: String 
}

export interface OnboardingVerifyResponse {
  message?: string;
  sessionStatus?: 'WORKSPACE_READY' | 'INVITATION_PENDING' | 'SETUP_AVAILABLE' | 'ACCOUNT_RESTRICTED' | 'GROUP_WORKSPACE_READY' | 'WORKING_PENDING';
  invitations?: PendingInvitation[];
  workspaces?: MerchantWorkspace[];
  activeMerchantId?: string | null;
  groupId?: string | null;
  groupName?: string | null;
  hasMerchant: boolean;
  assignmentAuthority?: boolean;
  merchantData?: MemberProfile;
  invitationLink?: string | null;
}

export interface PendingInvitation {
  invitationId: string;
  targetDomain: 'MERCHANT' | 'STORE';
  targetId: string;
  expiresAt: string;
}

@Injectable({
  providedIn: 'root',
})
export class AuthService {
  private readonly apiService = inject(ApiService);
  readonly workspace = inject(WorkspaceRequestContext);
  readonly merchantChoices = signal<MerchantWorkspace[]>([]);
  readonly groupWorkspace = signal<{ id: string; name: string } | null>(null);
  readonly groupInfo = signal<{ id: string; name: string } | null>(null);
  readonly activeMerchantId = this.workspace.merchantId.asReadonly();
  readonly activeMembershipDomain = this.workspace.membershipDomain.asReadonly();
  readonly activeMembershipId = this.workspace.membershipId.asReadonly();
  readonly activeWorkspace = computed(() => {
    const merchantId = this.activeMerchantId();
    if (!merchantId) return null;
    const domain = this.workspace.membershipDomain();
    const membershipId = this.workspace.membershipId();
    const matches = this.merchantChoices().filter(
      (workspace) =>
        workspace.merchantId === merchantId &&
        (!membershipId || workspace.membershipId === membershipId) &&
        (!domain || (workspace.membershipDomain ?? null) === domain),
    );
    return matches.length === 1 ? matches[0] : null;
  });

  readonly isBusiness = computed(
    () =>
      this.currentAuthState() === AuthState.AUTHENTICATED &&
      this.activeWorkspace()?.membershipType === 'BUSINESS_OWNER',
  );
  readonly merchantName = computed(
    () =>
      this.merchantChoices().find((m) => m.merchantId === this.activeMerchantId())?.displayName ??
      'Business',
  );

  private readonly userProfile = signal<MemberProfile | null>(null);
  private readonly authState = signal<AuthState>(AuthState.INITIALIZING);
  private readonly appInitializing = signal<boolean>(true);

  private sessionVerification$: Observable<boolean> | null = null;

  public readonly currentAuthState = computed(() => this.authState());
  public get AuthState(): AuthState {
    return this.authState();
  }
  public readonly isAppInitializing = computed(() => this.appInitializing());
  public readonly sessionIdentity = computed(() =>
    this.userProfile()?.email && this.activeMerchantId()
      ? `${this.userProfile()!.email}:${this.activeMerchantId()}`
      : '',
  );
  /** Khóa ngữ cảnh phân biệt rõ Merchant, MembershipDomain và MembershipId để cô lập cache/store. */
  public readonly workspaceContextKey = computed(() => {
    const email = this.userProfile()?.email;
    const merchantId = this.activeMerchantId();
    if (!email || !merchantId) return '';
    const domain = this.workspace.membershipDomain() ?? this.activeWorkspace()?.membershipDomain ?? '';
    const membershipId = this.workspace.membershipId() ?? this.activeWorkspace()?.membershipId ?? '';
    return `${email}:${merchantId}:${domain}:${membershipId}`;
  });
  public readonly userName = computed(() => this.userProfile()?.username);
  public readonly userEmail = computed(() => this.userProfile()?.email ?? '');
  public readonly userNameFirstChar = computed(() => this.userProfile()?.username?.charAt(0) ?? '');

  public get memberName(): string {
    return this.userName() ?? '';
  }

  public get memberNameFirstChar(): string {
    return this.userNameFirstChar() ?? '';
  }

  private readonly invitationId = signal<String>('');

  public readonly isinvitationId = computed(() => this.invitationId());

  readonly assignmentAuthority = signal(false);
  readonly sessionStatus = signal<OnboardingVerifyResponse['sessionStatus']>(undefined);
  readonly sessionMessage = signal('');
  readonly pendingInvitations = signal<PendingInvitation[]>([]);

  private savedBusinessWorkspace(choices: MerchantWorkspace[], assignmentMode: boolean): string | null {
    const owners = choices.filter(workspace => workspace.membershipType === 'BUSINESS_OWNER');
    if (assignmentMode && owners.length !== 1) return null;
    return owners[0]?.merchantId ?? null;
  }

  private static readonly GROUP_SPACE_SENTINEL = '__GROUP__';
  private static readonly WORKSPACE_KEY_PREFIX = 'ws:';

  private serializeWorkspace(choice: MerchantWorkspace): string {
    return `${AuthService.WORKSPACE_KEY_PREFIX}${choice.merchantId}|${choice.membershipDomain ?? ''}|${choice.membershipId}|${choice.storeId ?? ''}`;
  }

  private findUniqueWorkspace(
    choices: MerchantWorkspace[],
    selector: WorkspaceSelector | null | undefined,
  ): MerchantWorkspace | null {
    if (!selector?.merchantId) return null;
    const matches = choices.filter(
      (choice) =>
        choice.merchantId === selector.merchantId &&
        (!selector.membershipId || choice.membershipId === selector.membershipId) &&
        (!selector.membershipDomain ||
          (choice.membershipDomain ?? null) === selector.membershipDomain) &&
        (selector.storeId === undefined ||
          selector.storeId === null ||
          (choice.storeId ?? null) === selector.storeId),
    );
    return matches.length === 1 ? matches[0] : null;
  }

  private resolveSavedWorkspace(
    choices: MerchantWorkspace[],
    saved: string | null,
    assignmentMode: boolean,
  ): MerchantWorkspace | null {
    if (!saved || saved === AuthService.GROUP_SPACE_SENTINEL) return null;
    if (saved === 'BUSINESS') {
      const merchantId = this.savedBusinessWorkspace(choices, assignmentMode);
      return merchantId ? this.findUniqueWorkspace(choices, { merchantId }) : null;
    }
    if (saved.startsWith(AuthService.WORKSPACE_KEY_PREFIX)) {
      const [merchantId, rawDomain, membershipId, rawStoreId] = saved
        .slice(AuthService.WORKSPACE_KEY_PREFIX.length)
        .split('|');
      if (!merchantId) return null;
      return this.findUniqueWorkspace(choices, {
        merchantId,
        membershipDomain: (rawDomain || null) as MembershipDomain | null,
        membershipId: membershipId || null,
        storeId: rawStoreId || null,
      });
    }
    return this.findUniqueWorkspace(choices, { merchantId: saved });
  }

  private applyWorkspaceSelection(choice: MerchantWorkspace | null): void {
    if (!choice) {
      this.workspace.selectWorkspace(null);
      return;
    }
    this.workspace.selectWorkspace({
      merchantId: choice.merchantId,
      membershipId: choice.membershipId,
      membershipDomain: choice.membershipDomain ?? null,
      storeId: choice.storeId ?? null,
    });
  }

  public verifySession(options?: { silent?: boolean }): Observable<boolean> {
    const silent = options?.silent === true;
    if (!silent && this.sessionVerification$) {
      return this.sessionVerification$;
    }

    const request$ = this.apiService
      .get<OnboardingVerifyResponse>('/api/v1/me', undefined, undefined, { silent })
      .pipe(
        map((res: OnboardingVerifyResponse) => {
          this.sessionStatus.set(res.sessionStatus);
          this.groupWorkspace.set(res.sessionStatus === 'GROUP_WORKSPACE_READY' && res.groupId && res.groupName
            ? { id: res.groupId, name: res.groupName }
            : null);
          this.groupInfo.set(res.groupId && res.groupName
            ? { id: res.groupId, name: res.groupName }
            : null);
          this.sessionMessage.set(res.message ?? '');
          this.pendingInvitations.set(res.invitations ?? []);
          this.invitationId.set('');
          this.assignmentAuthority.set(res.assignmentAuthority === true);
          const choices = res.workspaces ?? [];
          if (
            res.hasMerchant &&
            res.invitationLink == null &&
            (!res.merchantData?.email ||
              !choices.length ||
              choices.some((m) => !m.merchantId || !m.membershipId))
          ) {
            throw new Error('CORRUPTED_MERCHANT_STATE');
          } else if (res.invitationLink != null && !res.hasMerchant) {
            this.invitationId.set(res.invitationLink);
            this.authState.set(AuthState.AUTHENTICATED);
            this.userProfile.set(res.merchantData ?? null);
            return true;
          }

          this.merchantChoices.set(choices);
          const isGroupReady = res.sessionStatus === 'GROUP_WORKSPACE_READY';
          const saved = this.readWorkspace(res.merchantData?.email);
          const explicitlyGroup = saved === AuthService.GROUP_SPACE_SENTINEL;

          const currentSelection = this.workspace.merchantId()
            ? this.findUniqueWorkspace(choices, {
                merchantId: this.workspace.merchantId()!,
                membershipId: this.workspace.membershipId(),
                membershipDomain: this.workspace.membershipDomain(),
              })
            : null;
          const savedSelection = explicitlyGroup
            ? null
            : this.resolveSavedWorkspace(choices, saved, res.assignmentAuthority === true);
          const activeFromServer =
            !explicitlyGroup && res.activeMerchantId
              ? this.findUniqueWorkspace(choices, { merchantId: res.activeMerchantId })
              : null;

          // Chỉ tự chọn khi xác định duy nhất một Workspace hợp lệ; nếu mơ hồ nhiều domain/membership thì giữ null để yêu cầu chọn rõ ràng.
          const resolvedChoice = explicitlyGroup
            ? null
            : (currentSelection ??
              savedSelection ??
              activeFromServer ??
              (!isGroupReady && choices.length === 1 ? choices[0] : null));

          this.applyWorkspaceSelection(resolvedChoice);
          this.userProfile.set(res.merchantData ?? null);
          if (!res.hasMerchant) {
            this.authState.set(AuthState.UNAUTHENTICATED);
            return false;
          }

          this.authState.set(AuthState.AUTHENTICATED);
          this.userProfile.set(res.merchantData ?? null);
          return true;
        }),
        catchError((error) => {
          this.merchantChoices.set([]);
          this.groupWorkspace.set(null);
          this.groupInfo.set(null);
          this.sessionStatus.set(undefined);
          this.sessionMessage.set('');
          this.pendingInvitations.set([]);
          this.workspace.selectWorkspace(null);
          this.userProfile.set(null);
          this.authState.set(AuthState.UNAUTHENTICATED);
          return silent ? of(false) : throwError(() => error);
        }),
        defaultIfEmpty(false),
        finalize(() => {
          this.appInitializing.set(false);
          if (!silent) {
            this.sessionVerification$ = null;
          }
        }),
        shareReplay(1),
      );

    if (silent) {
      return request$;
    }
    this.sessionVerification$ = request$;
    return request$;
  }

  public selectWorkspace(selector: WorkspaceSelector): boolean {
    const target = this.findUniqueWorkspace(this.merchantChoices(), selector);
    if (!target) return false;
    this.applyWorkspaceSelection(target);
    this.saveWorkspace(this.serializeWorkspace(target));
    return true;
  }

  public selectMerchant(merchantId: string): boolean {
    return this.selectWorkspace({ merchantId });
  }

  /** Quay lại không gian Hệ thống kinh doanh (Group Workspace) và xóa X-Merchant-Id hiện hành. */
  public enterGroupSpace(): void {
    this.workspace.invalidateRequests();
    this.workspace.selectWorkspace(null);
    this.saveWorkspace(AuthService.GROUP_SPACE_SENTINEL);
  }

  public selectBusiness(): void {
    const businessWorkspace = this.merchantChoices().find(
      (workspace) => workspace.membershipType === 'BUSINESS_OWNER',
    );

    if (!businessWorkspace) {
      return;
    }

    this.selectMerchant(businessWorkspace.merchantId);
  }

  private readWorkspace(email?: string): string | null {
    try {
      return email ? sessionStorage.getItem(`finpos_workspace:${email}`) : null;
    } catch {
      return null;
    }
  }
  private saveWorkspace(value: string): void {
    try {
      if (this.userProfile()?.email)
        sessionStorage.setItem(`finpos_workspace:${this.userProfile()!.email}`, value);
    } catch {
      /* Persistence is optional; server-verified in-memory selection remains valid. */
    }
  }

  public logout(): void {
    const email = this.userProfile()?.email;
    if (email) {
      try {
        sessionStorage.removeItem(`finpos_workspace:${email}`);
        localStorage.removeItem(`finpos_workspace:${email}`);
      } catch {
        // Bỏ qua lỗi storage bị khóa ở chế độ riêng tư
      }
    }
    try {
      const toClear: string[] = [];
      for (let i = 0; i < sessionStorage.length; i++) {
        const key = sessionStorage.key(i);
        if (
          key &&
          (key.startsWith('posadvance_checkout_attempt:') || key.startsWith('pos_parked_orders_'))
        ) {
          toClear.push(key);
        }
      }
      toClear.forEach((key) => sessionStorage.removeItem(key));
    } catch {
      // Bỏ qua lỗi storage bị khóa ở chế độ riêng tư
    }
    this.groupWorkspace.set(null);
    this.authState.set(AuthState.UNAUTHENTICATED);
    this.userProfile.set(null);
    this.sessionStatus.set(undefined);
    this.sessionMessage.set('');
    this.pendingInvitations.set([]);
    this.merchantChoices.set([]);
    this.workspace.selectWorkspace(null);

    const csrfCookieMatch = document.cookie.match(new RegExp('(^| )XSRF-TOKEN=([^;]+)'));
    const csrfToken = csrfCookieMatch ? decodeURIComponent(csrfCookieMatch[2]) : '';

    if (!csrfToken) {
      window.location.href = '/login';
      return;
    }

    const form = document.createElement('form');
    form.method = 'POST';
    form.action = '/api/v1/auth/logout';
    form.style.display = 'none';

    const csrfInput = document.createElement('input');
    csrfInput.type = 'hidden';
    csrfInput.name = '_csrf';
    csrfInput.value = csrfToken;

    form.appendChild(csrfInput);
    document.body.appendChild(form);
    form.submit();
  }
}
