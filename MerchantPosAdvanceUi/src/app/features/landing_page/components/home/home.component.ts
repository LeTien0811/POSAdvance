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

  onGetStarted(): void {
    if (this.authService.currentAuthState() === AuthState.AUTHENTICATED) {
      this.router.navigate(['/dashboard']);
      return;
    }
    this.router.navigate(['/setup-wizard']);
  }

  scrollToBenefits(): void {
    const element = document.getElementById('benefits-section');
    if (element) {
      element.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }
}
