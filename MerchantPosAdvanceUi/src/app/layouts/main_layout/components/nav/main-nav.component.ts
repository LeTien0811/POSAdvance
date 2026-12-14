import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { NgIcon } from '@ng-icons/core';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { AuthState } from '../../../../shared/interfaces/auth.interface';

export interface NavLinkItem {
  label: string;
  sectionId?: string;
  route?: string;
}

@Component({
  selector: 'layout-main-nav',
  standalone: true,
  imports: [CommonModule, RouterModule, NgIcon],
  templateUrl: './main-nav.component.html',
  styleUrls: ['./main-nav.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MainNavLayoutComponent {
  private readonly router = inject(Router);
  private readonly authService = inject(AuthService);

  readonly isMobileMenuOpen = signal<boolean>(false);

  // Trạng thái đăng nhập đồng bộ từ session state, không tự động gọi API verify tại landing page
  readonly isAuthenticated = computed(
    () => this.authService.currentAuthState() === AuthState.AUTHENTICATED,
  );
  readonly userName = computed(() => this.authService.userName() ?? '');
  readonly userInitial = computed(() => this.authService.userNameFirstChar() || 'P');

  readonly navLinks: NavLinkItem[] = [
    { label: 'Tổng quan', sectionId: 'home-section' },
    { label: 'Tính năng', sectionId: 'benefits-section' },
    { label: 'Kiến trúc Group', sectionId: 'our-mission-section' },
    { label: 'Thông tin', sectionId: 'footer' },
  ];

  toggleMobileMenu(): void {
    this.isMobileMenuOpen.update((open) => !open);
  }

  closeMobileMenu(): void {
    this.isMobileMenuOpen.set(false);
  }

  navigateToSection(sectionId?: string): void {
    this.closeMobileMenu();
    if (!sectionId) return;

    const element = document.getElementById(sectionId);
    if (element) {
      const reduced =
        typeof window !== 'undefined' &&
        window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      element.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' });
    }
  }

  login(): void {
    this.closeMobileMenu();
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  handlePrimaryAction(): void {
    this.closeMobileMenu();

    if (this.isAuthenticated()) {
      this.router.navigate(['/dashboard']);
      return;
    }

    this.router.navigate(['/workspace-start']);
  }
}
