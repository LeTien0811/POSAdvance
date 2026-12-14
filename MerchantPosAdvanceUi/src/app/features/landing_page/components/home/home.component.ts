import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { NgIcon } from '@ng-icons/core';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { AuthState } from '../../../../shared/interfaces/auth.interface';

@Component({
  selector: 'app-home-component-landing',
  standalone: true,
  imports: [CommonModule, NgIcon],
  templateUrl: './home.component.html',
  styleUrls: ['./home.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HomeComponentLanding {
  private readonly router = inject(Router);
  private readonly authService = inject(AuthService);

  onLogin(): void {
    if (this.authService.currentAuthState() === AuthState.AUTHENTICATED) {
      this.router.navigate(['/dashboard']);
      return;
    }
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  onGetStarted(): void {
    if (this.authService.currentAuthState() === AuthState.AUTHENTICATED) {
      this.router.navigate(['/dashboard']);
      return;
    }
    this.router.navigate(['/workspace-start']);
  }

  scrollToBenefits(): void {
    const element = document.getElementById('benefits-section');
    if (element) {
      const reduced =
        typeof window !== 'undefined' &&
        window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      element.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' });
    }
  }
}
