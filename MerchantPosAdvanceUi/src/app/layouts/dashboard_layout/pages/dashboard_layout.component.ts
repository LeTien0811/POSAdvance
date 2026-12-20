import { AuthService } from '../../../core/services/merchants/auth.service';
import { allowsPosStorePicker } from '../../../core/authorization/authorization.model';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { BusinessStateResetService } from '../../../core/authorization/business-state-reset.service';
import { StoreContextService } from '../../../core/services/merchants/store-context.service';
import { policyForRoute } from '../models/dashboard.navigation';
import { Router, NavigationEnd } from '@angular/router';
import { computed, DestroyRef, effect, inject, untracked } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Subject, catchError, filter, map, merge, of, startWith, switchMap, timer } from 'rxjs';
import {
  ChangeDetectionStrategy,
  Component,
  HostListener,
  OnInit,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterOutlet } from '@angular/router';
import { DashboardNavComponent } from '../components/nav/dashboard_nav.component';
import { DrawerModule } from 'primeng/drawer';
import { DashboardSidebarComponent } from '../components/sidebar/dashboard_sidebar.component';
import {
  EffectiveShiftStatus,
  OperationalShiftService,
  OperationalStatus,
  OwnMembershipSummary,
  OwnWorkTermSummary,
  SHIFT_BROADCAST_CHANNEL,
  allowsBusinessView,
  formatInStoreZone,
} from '../../../core/services/finance/operational-shift.service';
import { AuthorizationInvalidationService } from '../../../core/authorization/authorization-invalidation.service';
import { ToastModule } from 'primeng/toast';

@Component({
  selector: 'layout-dash-boardayout',
  standalone: true,
  imports: [
    CommonModule,
    RouterOutlet,
    DashboardNavComponent,
    DashboardSidebarComponent,
    DrawerModule,
    ToastModule,
  ],
  templateUrl: './dashboard_layout.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashBoardayout implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  readonly auth = inject(AuthService);
  readonly context = inject(StoreContextService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly routeUrl = toSignal(this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(e => (e as NavigationEnd).urlAfterRedirects), startWith(this.router.url)));
  private readonly shifts = inject(OperationalShiftService);
  private readonly shiftDenied = inject(AuthorizationInvalidationService).operationalShiftDenied;
  private readonly businessReset = inject(BusinessStateResetService);
  private readonly shiftRecheck = new Subject<void>();
  readonly ownMembership = signal<OwnMembershipSummary | null>(null);
  readonly ownWorkTerms = signal<OwnWorkTermSummary[]>([]);
  readonly localNowMs = signal(Date.now());
  private profileLoadedForKey = '';
  private expiryRecheckKey = '';
  readonly shiftScope = computed(() => {
    const store = this.context.currentStoreId();
    if (!store || !this.authorization.ready() || this.authorization.isOwner() || this.auth.isBusiness()) return null;
    return { store, key: JSON.stringify([this.authorization.subjectId(), this.authorization.membershipDomain(),
      this.authorization.membershipId(), this.context.merchantId(), store]) };
  });
  private readonly shiftResult = toSignal(toObservable(this.shiftScope).pipe(switchMap(scope => scope
    ? merge(
        timer(0, 10000).pipe(map(() => false)),
        this.shiftDenied.pipe(map(() => true)),
        this.shiftRecheck.pipe(map(() => false)),
      ).pipe(
        switchMap(denied => {
          const request = this.shifts.own(scope.store).pipe(
            map(status => ({ key: scope.key, status, receivedAtMs: Date.now() })),
            catchError(() => of({ key: scope.key, status: null, receivedAtMs: Date.now() })),
          );
          return denied ? request.pipe(startWith({ key: scope.key, status: null, receivedAtMs: Date.now() })) : request;
        }),
      )
    : of(null))));
  readonly currentOperationalStatus = computed<OperationalStatus | null>(() => {
    const scope = this.shiftScope();
    const current = this.shiftResult();
    if (!scope || !current || current.key !== scope.key) return null;
    return current.status;
  });
  readonly estimatedServerNowMs = computed(() => {
    const res = this.shiftResult();
    const tick = this.localNowMs();
    if (!res?.status?.serverTime) return tick;
    const serverMs = Date.parse(res.status.serverTime);
    if (Number.isNaN(serverMs)) return tick;
    return serverMs + Math.max(0, tick - res.receivedAtMs);
  });
  readonly shiftDeadlineMs = computed(() => {
    const st = this.currentOperationalStatus();
    const iso = st?.authorizedUntil ?? st?.shift?.authorizedUntil;
    if (!iso) return null;
    const ms = Date.parse(iso);
    return Number.isNaN(ms) ? null : ms;
  });
  readonly countdownExpired = computed(() => {
    const st = this.currentOperationalStatus();
    if (!st || !st.required || st.exempt) return false;
    const effective = st.effectiveStatus ?? st.status;
    if (effective !== 'OPEN') return false;
    const deadline = this.shiftDeadlineMs();
    return deadline !== null && this.estimatedServerNowMs() >= deadline;
  });
  readonly shiftStatus = computed<EffectiveShiftStatus | null>(() => {
    const st = this.currentOperationalStatus();
    if (!st) return null;
    if (this.countdownExpired()) return 'EXPIRED';
    return st.effectiveStatus ?? st.status;
  });
  readonly shiftRemainingMinutes = computed(() => {
    const deadline = this.shiftDeadlineMs();
    const st = this.currentOperationalStatus();
    if (!deadline || !st || !st.required || st.exempt || this.shiftStatus() !== 'OPEN') return null;
    return Math.max(0, Math.ceil((deadline - this.estimatedServerNowMs()) / 60000));
  });
  readonly shiftExpiringSoon = computed(() => {
    const mins = this.shiftRemainingMinutes();
    return mins !== null && mins > 0 && mins <= 15;
  });
  readonly shiftDeadlineText = computed(() => {
    const st = this.currentOperationalStatus();
    const iso = st?.authorizedUntil ?? st?.shift?.authorizedUntil;
    return iso ? formatInStoreZone(iso) : null;
  });
  readonly shiftLockReason = computed(() => {
    const st = this.shiftStatus();
    switch (st) {
      case 'EXPIRED':
        return 'Ca vận hành đã hết thời hạn. Vui lòng chờ quản lý gia hạn hoặc đối chiếu/kết ca.';
      case 'CLOSING':
        return 'Quản lý đã bắt đầu kết ca. Phiên làm việc tạm khóa thao tác mới.';
      case 'CLOSED':
        return 'Ca vận hành đã đóng và kết thúc đối chiếu.';
      case 'NO_ACTIVE_SHIFT':
        return 'Chưa có ca vận hành được mở cho bạn tại chi nhánh này.';
      default:
        return 'Đang xác minh trạng thái ca vận hành với máy chủ...';
    }
  });
  readonly shiftBlocked = computed(() => {
    const scope = this.shiftScope();
    if (!scope) return false;
    if (this.countdownExpired()) return true;
    return !allowsBusinessView(scope.key, this.shiftResult());
  });
  constructor() {
    timer(1000, 1000)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.localNowMs.set(Date.now()));
    if (typeof BroadcastChannel !== 'undefined') {
      try {
        const channel = new BroadcastChannel(SHIFT_BROADCAST_CHANNEL);
        channel.onmessage = () => this.recheckShift();
        this.destroyRef.onDestroy(() => channel.close());
      } catch {
        /* Bỏ qua nếu môi trường không hỗ trợ BroadcastChannel. */
      }
    }
    effect(() => {
      const url = this.routeUrl() ?? '';
      const scope = this.shiftScope();
      const status = this.shiftStatus();
      const st = this.currentOperationalStatus();
      if (this.countdownExpired() && st?.shift) {
        const key = `${st.shift.id}:${st.shift.version}:${st.shift.authorizedUntil ?? ''}`;
        if (this.expiryRecheckKey !== key) {
          this.expiryRecheckKey = key;
          untracked(() => this.recheckShift());
        }
      }
      if (this.shiftBlocked()) {
        untracked(() => {
          // Xóa dữ liệu nghiệp vụ khỏi bộ nhớ (và storage tạm nếu ca CLOSED) khi nhân viên ngoài ca.
          this.businessReset.clearInMemory();
          if (status === 'CLOSED') {
            this.businessReset.clearClosedShiftStorage({
              merchantId: this.context.merchantId(),
              domain: this.authorization.membershipDomain(),
              membershipId: this.authorization.membershipId(),
              storeId: this.context.currentStoreId(),
              subjectId: this.authorization.subjectId(),
            });
          }
          if (scope && this.profileLoadedForKey !== scope.key) {
            this.profileLoadedForKey = scope.key;
            this.shifts.ownMembership().pipe(catchError(() => of(null))).subscribe((res) => {
              this.ownMembership.set(res?.data ?? null);
            });
            this.shifts.ownWorkTerms().pipe(catchError(() => of(null))).subscribe((res) => {
              this.ownWorkTerms.set(res?.content ?? []);
            });
          }
        });
        return;
      }
      if (this.auth.isBusiness()) return;
      if (this.authorization.loading() || this.router.currentNavigation()) return;
      if (this.authorization.ready()
          && allowsPosStorePicker(url, this.context.contextType(), this.context.workingContext?.())) return;
      if (this.authorization.ready() && !this.authorization.commands().length) {
        this.router.navigate([this.authorization.hasView('GROUP_WORKSPACE') ? '/workspace-start' : '/forbidden']);
        return;
      }
      if (this.authorization.ready() && url.startsWith('/dashboard/') && !this.authorization.canAccess(policyForRoute(url, this.context.contextType()))) {
        const target = this.authorization.landingRoute();
        this.router.navigateByUrl(target && target !== '/forbidden' ? target : '/forbidden');
      }
    });
  }
  recheckShift() { this.shiftRecheck.next(); }
  switchWorkspace() { this.router.navigate(['/workspace-start']); }

  @HostListener('window:focus')
  onWindowFocus(): void {
    if (this.shiftScope()) {
      this.recheckShift();
    }
  }

  @HostListener('document:visibilitychange')
  onVisibilityChange(): void {
    if (typeof document !== 'undefined' && !document.hidden && this.shiftScope()) {
      this.recheckShift();
    }
  }
  selectMerchant(event: Event) { this.auth.selectMerchant((event.target as HTMLSelectElement).value); }
  selectStore(event: Event) {
    this.authorization.invalidate();
    this.context.setCurrentStore((event.target as HTMLSelectElement).value);
    this.authorization.refresh().subscribe();
  }
  readonly isDesktop = signal<boolean>(true);
  readonly isDesktopSidebarOpen = signal<boolean>(true);
  readonly mobileDrawerVisible = signal<boolean>(false);

  // Thuộc tính tương thích ngược cho template hoặc code bên ngoài nếu cần
  get visible(): boolean {
    return this.isDesktop() ? this.isDesktopSidebarOpen() : this.mobileDrawerVisible();
  }
  set visible(val: boolean) {
    if (this.isDesktop()) {
      this.isDesktopSidebarOpen.set(val);
    } else {
      this.mobileDrawerVisible.set(val);
    }
  }

  ngOnInit(): void {
    this.updateScreenMode();
  }

  @HostListener('window:resize')
  onWindowResize(): void {
    this.updateScreenMode();
  }

  private updateScreenMode(): void {
    if (typeof window !== 'undefined') {
      const desktop = window.innerWidth >= 1024;
      this.isDesktop.set(desktop);
      if (desktop) {
        this.mobileDrawerVisible.set(false);
      }
    }
  }

  toggleSidebar(): void {
    if (this.isDesktop()) {
      this.isDesktopSidebarOpen.update((open) => !open);
    } else {
      this.mobileDrawerVisible.update((open) => !open);
    }
  }

  closeMobileDrawer(): void {
    this.mobileDrawerVisible.set(false);
  }
}
