import {
  AfterViewInit,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  OnInit,
  ViewChild,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { AuthService } from '../../../core/services/merchants/auth.service';
import { AuthState } from '../../../shared/interfaces/auth.interface';
import {
  BUSINESS_BENEFITS,
  DEMO_AI_CITATIONS,
  DEMO_FINANCE_MONTHS,
  DEMO_INVENTORY_ROWS,
  DEMO_ORDER_LINES,
  DEMO_PAYMENT_METHODS,
  DEMO_ROLE_DEFINITIONS,
  DemoAiCitation,
  DemoPaymentMethod,
  DemoRoleKey,
  LANDING_NAV_ITEMS,
} from './landing-v5.data';
import { LandingV5ScrollService } from './landing-v5-scroll.service';

/**
 * Landing Page POSAdvance theo định hướng Minimalist Business SaaS (LANDING-02):
 * - Ngôn ngữ kinh doanh phổ thông, gần gũi với chủ cửa hàng, hộ kinh doanh và doanh nghiệp vừa & nhỏ.
 * - Cuộn trang tự nhiên, bố cục hai cột cân đối xen kẽ, khoảng trắng rộng, bỏ hoàn toàn sticky track kéo dài.
 * - Toàn bộ CSS cô lập trong component host; CTA kết nối trực tiếp luồng xác thực hiện hữu.
 */
@Component({
  selector: 'app-landing-v5',
  standalone: true,
  imports: [],
  providers: [LandingV5ScrollService],
  templateUrl: './landing-v5.component.html',
  styleUrls: ['./landing-v5.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LandingV5Component implements OnInit, AfterViewInit, OnDestroy {
  private readonly router = inject(Router);
  private readonly authService = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  readonly scrollEngine = inject(LandingV5ScrollService);

  @ViewChild('landingRoot', { static: true })
  private readonly landingRootRef!: ElementRef<HTMLElement>;

  readonly navItems = LANDING_NAV_ITEMS;
  readonly benefits = BUSINESS_BENEFITS;
  readonly orderLines = DEMO_ORDER_LINES;
  readonly financeMonths = DEMO_FINANCE_MONTHS;

  readonly paymentMethods = DEMO_PAYMENT_METHODS;
  readonly activePaymentMethod = signal<DemoPaymentMethod>(DEMO_PAYMENT_METHODS[0]);

  readonly inventoryFilter = signal<'all' | 'low' | 'ok'>('all');
  readonly visibleInventoryRows = computed(() => {
    const mode = this.inventoryFilter();
    if (mode === 'all') {
      return DEMO_INVENTORY_ROWS;
    }
    return DEMO_INVENTORY_ROWS.filter((row) => row.status === mode);
  });

  readonly roleDefinitions = DEMO_ROLE_DEFINITIONS;
  readonly activeRoleKey = signal<DemoRoleKey>('system_owner');
  readonly activeRole = computed(
    () =>
      DEMO_ROLE_DEFINITIONS.find((role) => role.key === this.activeRoleKey()) ??
      DEMO_ROLE_DEFINITIONS[0],
  );

  readonly aiCitations = DEMO_AI_CITATIONS;
  readonly activeCitation = signal<DemoAiCitation>(DEMO_AI_CITATIONS[0]);

  readonly mobileMenuOpen = signal<boolean>(false);

  /** Trạng thái đăng nhập thực từ AuthService, không giả lập phiên đăng nhập. */
  readonly hasWorkspace = computed(() => {
    const status = this.authService.sessionStatus();
    return (
      this.authService.currentAuthState() === AuthState.AUTHENTICATED ||
      status === 'GROUP_WORKSPACE_READY' ||
      status === 'WORKSPACE_READY'
    );
  });

  readonly needsOnboarding = computed(() => {
    if (this.hasWorkspace()) return false;
    const status = this.authService.sessionStatus();
    return (
      status === 'SETUP_AVAILABLE' ||
      status === 'INVITATION_PENDING' ||
      status === 'WORKING_PENDING'
    );
  });

  readonly isAuthenticated = computed(() => this.hasWorkspace() || this.needsOnboarding());

  readonly primaryCtaLabel = computed(() => {
    if (this.hasWorkspace()) return 'Vào không gian làm việc';
    if (this.needsOnboarding()) return 'Tiếp tục thiết lập';
    return 'Đăng nhập';
  });

  readonly secondaryCtaLabel = computed(() => {
    if (this.hasWorkspace()) return 'Hệ thống kinh doanh';
    if (this.needsOnboarding()) return 'Đăng xuất';
    return 'Thiết lập kinh doanh';
  });

  ngOnInit(): void {
    // Thăm dò phiên âm thầm qua BFF (/api/v1/me) để không chuyển hướng người dùng ẩn danh.
    this.authService
      .verifySession({ silent: true })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe();
  }

  ngAfterViewInit(): void {
    this.scrollEngine.mount(this.landingRootRef.nativeElement);
  }

  ngOnDestroy(): void {
    this.scrollEngine.unmount();
  }

  toggleMobileMenu(): void {
    this.mobileMenuOpen.update((open) => !open);
  }

  jumpToSection(sectionId: string): void {
    this.mobileMenuOpen.set(false);
    this.scrollEngine.scrollToSection(sectionId);
  }

  selectPaymentMethod(method: DemoPaymentMethod): void {
    this.activePaymentMethod.set(method);
  }

  setInventoryFilter(mode: 'all' | 'low' | 'ok'): void {
    this.inventoryFilter.set(mode);
  }

  selectRole(key: DemoRoleKey): void {
    this.activeRoleKey.set(key);
  }

  selectCitation(citation: DemoAiCitation): void {
    this.activeCitation.set(citation);
  }

  /**
   * Kết nối luồng đăng nhập thật hoặc đi thẳng vào không gian làm việc/thiết lập khi đã có phiên.
   */
  onLoginCta(): void {
    this.mobileMenuOpen.set(false);
    if (this.hasWorkspace()) {
      const target =
        this.authService.sessionStatus() === 'GROUP_WORKSPACE_READY' &&
        !this.authService.activeMerchantId()
          ? '/workspace-start'
          : '/dashboard';
      void this.router.navigate([target]);
      return;
    }
    if (this.needsOnboarding()) {
      const target =
        this.authService.sessionStatus() === 'SETUP_AVAILABLE'
          ? '/setup-wizard'
          : '/workspace-start';
      void this.router.navigate([target]);
      return;
    }
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  onWorkspaceCta(): void {
    this.mobileMenuOpen.set(false);
    if (this.hasWorkspace()) {
      void this.router.navigate(['/workspace-start']);
      return;
    }
    if (this.needsOnboarding()) {
      this.authService.logout();
      return;
    }
    void this.router.navigate(['/workspace-start']);
  }

  onLogoutCta(): void {
    this.mobileMenuOpen.set(false);
    this.authService.logout();
  }
}
