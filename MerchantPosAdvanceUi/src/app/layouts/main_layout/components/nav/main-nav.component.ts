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
  readonly userName = computed(() => this.authService.userName);
  readonly userInitial = computed(() => this.authService.userNameFirstChar || 'M');

  readonly navLinks: NavLinkItem[] = [
    { label: 'Trang chủ', sectionId: 'home-section' },
    { label: 'Lợi ích', sectionId: 'benefits-section' },
    { label: 'Sứ mệnh', sectionId: 'our-mission-section' },
    { label: 'Giải pháp POS', sectionId: 'benefits-section' },
    { label: 'Hỗ trợ', route: '#footer' },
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
      element.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }

  handlePrimaryAction(): void {
    this.closeMobileMenu();

    if (this.isAuthenticated()) {
      this.router.navigate(['/dashboard']);
      return;
    }

    this.router.navigate(['/setup-wizard']);
  }
}
