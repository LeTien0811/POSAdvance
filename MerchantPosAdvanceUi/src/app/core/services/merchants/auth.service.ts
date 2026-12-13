import { WorkspaceRequestContext } from './workspace-request-context.service';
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
  readonly activeMerchantId = this.workspace.merchantId.asReadonly();
  readonly activeWorkspace = computed(
    () =>
      this.merchantChoices().find(
        (workspace) => workspace.merchantId === this.activeMerchantId(),
      ) ?? null,
  );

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
  public readonly userName = computed(() => this.userProfile()?.username);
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

  public verifySession(): Observable<boolean> {
    if (this.sessionVerification$) {
      return this.sessionVerification$;
    }

    this.sessionVerification$ = this.apiService
      .get<OnboardingVerifyResponse>('/api/v1/me')
      .pipe(
        map((res: OnboardingVerifyResponse) => {
          this.sessionStatus.set(res.sessionStatus);
          this.groupWorkspace.set(res.sessionStatus === 'GROUP_WORKSPACE_READY' && res.groupId && res.groupName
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

          this.merchantChoices.set(res.workspaces ?? []);
          const saved = this.readWorkspace(res.merchantData?.email);

          const savedMerchantId =
            saved === 'BUSINESS'
              ? this.savedBusinessWorkspace(choices, res.assignmentAuthority === true)
              : saved;

          const selected = this.workspace.merchantId() ?? savedMerchantId;

          const validSelected = choices.some((workspace) => workspace.merchantId === selected)
            ? selected
            : choices.some((workspace) => workspace.merchantId === res.activeMerchantId)
              ? res.activeMerchantId!
              : choices.length === 1
                ? choices[0].merchantId
                : null;

          this.workspace.selectMerchant(validSelected);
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
          this.sessionStatus.set(undefined);
          this.sessionMessage.set('');
          this.pendingInvitations.set([]);
          this.workspace.selectMerchant(null);
          this.userProfile.set(null);
          this.authState.set(AuthState.UNAUTHENTICATED);
          return throwError(() => error);
        }),
        defaultIfEmpty(false),
        finalize(() => {
          this.appInitializing.set(false);
          this.sessionVerification$ = null;
        }),
        shareReplay(1),
      );

    return this.sessionVerification$;
  }

  public selectMerchant(merchantId: string): boolean {
    if (!this.merchantChoices().some((m) => m.merchantId === merchantId)) return false;
    this.workspace.selectMerchant(merchantId);
    this.saveWorkspace(merchantId);
    return true;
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
      return email ? localStorage.getItem(`finpos_workspace:${email}`) : null;
    } catch {
      return null;
    }
  }
  private saveWorkspace(value: string): void {
    try {
      if (this.userProfile()?.email)
        localStorage.setItem(`finpos_workspace:${this.userProfile()!.email}`, value);
    } catch {
      /* Persistence is optional; server-verified in-memory selection remains valid. */
    }
  }

  public logout(): void {
    this.groupWorkspace.set(null);
    this.authState.set(AuthState.UNAUTHENTICATED);
    this.userProfile.set(null);
    this.sessionStatus.set(undefined);
    this.sessionMessage.set('');
    this.pendingInvitations.set([]);
    this.merchantChoices.set([]);
    this.workspace.selectMerchant(null);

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
