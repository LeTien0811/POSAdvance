import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { AuthService } from '../../../core/services/merchants/auth.service';
import { AuthState } from '../../../shared/interfaces/auth.interface';
import { LandingV5Component } from './landing-v5.component';

describe('LandingV5Component & LandingV5ScrollService (LANDING-02 Minimal Business SaaS)', () => {
  const authStateSignal = signal<AuthState>(AuthState.UNAUTHENTICATED);
  const authStub = {
    currentAuthState: authStateSignal.asReadonly(),
    sessionStatus: signal<undefined | 'WORKSPACE_READY'>(undefined),
    activeMerchantId: signal<string | null>(null),
    verifySession: vi.fn().mockReturnValue(of(false)),
    logout: vi.fn(),
  };

  beforeEach(async () => {
    authStateSignal.set(AuthState.UNAUTHENTICATED);
    authStub.sessionStatus.set(undefined);authStub.activeMerchantId.set(null);authStub.verifySession.mockClear();
    await TestBed.configureTestingModule({
      imports: [LandingV5Component],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authStub },
      ],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders all LANDING-02 business sections with official logos and zero technical jargon', () => {
    const fixture = TestBed.createComponent(LandingV5Component);
    fixture.detectChanges();

    const host: HTMLElement = fixture.nativeElement;
    const text = host.textContent ?? '';

    const requiredHeadings = [
      'Bán hàng dễ dàng.',
      'Quản lý nhẹ nhàng.',
      'Mọi công việc trong tầm tay.',
      'Tập trung phục vụ khách hàng.',
      'Nắm rõ từng mặt hàng.',
      'Hiểu rõ dòng tiền của bạn.',
      'Từ một cửa hàng đến nhiều điểm kinh doanh.',
      'Cùng đội ngũ vận hành hiệu quả.',
      'Thêm một người đồng hành trong công việc.',
      'Sẵn sàng cho bước phát triển tiếp theo.',
    ];
    for (const heading of requiredHeadings) {
      expect(text).toContain(heading);
    }

    // Chuẩn hóa thuật ngữ kinh doanh tiếng Việt
    expect(text).toContain('Hệ thống kinh doanh');
    expect(text).toContain('Đơn vị kinh doanh');
    expect(text).toContain('Điểm kinh doanh');
    expect(text).toContain('Nơi làm việc');
    expect(text).toContain('Trợ lý AI');
    expect(text).toContain('Minh họa');

    // Không chứa thuật ngữ kỹ thuật hay cam kết chưa được phê duyệt trên Landing Page
    const forbiddenTerms = [
      'Group',
      'Merchant',
      'Store',
      'WorkingContext',
      'Capability',
      'Idempotency-Key',
      'VerifiedScope',
      'GROUP_DIRECTORY',
      'GROUP_OWNER',
      'MoneyAccount',
      'Dùng thử miễn phí',
    ];
    for (const term of forbiddenTerms) {
      expect(text).not.toContain(term);
    }

    expect(host.querySelector('#pa-cta-modal')).toBeNull();
    expect(host.querySelector('img[src="assets/brand/logo-lockup-light.png"]')).not.toBeNull();
    expect(host.querySelector('img[src="assets/brand/logo-lockup-dark.png"]')).not.toBeNull();
  });

  it('supports interactive sales payment, inventory filter, staff role, and AI citation previews', () => {
    const fixture = TestBed.createComponent(LandingV5Component);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    comp.selectPaymentMethod(comp.paymentMethods[1]);
    expect(comp.activePaymentMethod().id).toBe('cash');

    expect(comp.visibleInventoryRows().length).toBe(4);
    comp.setInventoryFilter('low');
    expect(comp.visibleInventoryRows().length).toBe(2);
    comp.setInventoryFilter('ok');
    expect(comp.visibleInventoryRows().length).toBe(2);

    expect(comp.activeRole().key).toBe('system_owner');
    comp.selectRole('cashier');
    expect(comp.activeRole().key).toBe('cashier');
    expect(comp.activeRole().workplace).toContain('Quầy bán hàng');

    comp.selectCitation(comp.aiCitations[2]);
    expect(comp.activeCitation().id).toBe('c3');
  });

  it('mounts natural-scroll observer once without touching documentElement and cleans up on destroy', () => {
    const fixture = TestBed.createComponent(LandingV5Component);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    const rootEl = fixture.nativeElement.querySelector('.pa-landing-root') as HTMLElement;
    expect(comp.scrollEngine.isMounted()).toBe(true);
    expect(rootEl.classList.contains('pa-motion-ready')).toBe(true);
    expect(document.documentElement.classList.contains('pa-motion-ready')).toBe(false);

    // Gọi mount lần hai phải bỏ qua
    comp.scrollEngine.mount(rootEl);
    expect(comp.scrollEngine.isMounted()).toBe(true);

    fixture.destroy();
    expect(comp.scrollEngine.isMounted()).toBe(false);
    expect(rootEl.classList.contains('pa-motion-ready')).toBe(false);
  });

  it('routes onboarding CTA to /workspace-start for guests and /dashboard for authenticated users', () => {
    const fixture = TestBed.createComponent(LandingV5Component);
    const comp = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    expect(authStub.verifySession).toHaveBeenCalledWith({ silent: true });
    comp.onWorkspaceCta();
    expect(navSpy).toHaveBeenCalledWith(['/workspace-start']);

    authStateSignal.set(AuthState.AUTHENTICATED);
    fixture.detectChanges();

    comp.onLoginCta();
    expect(navSpy).toHaveBeenCalledWith(['/dashboard']);
  });
});
