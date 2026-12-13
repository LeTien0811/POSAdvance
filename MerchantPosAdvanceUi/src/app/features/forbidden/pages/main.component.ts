import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterModule } from '@angular/router';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
@Component({ selector: 'app-forbidden', standalone: true, imports: [RouterModule], templateUrl: './main.component.html', changeDetection: ChangeDetectionStrategy.OnPush })
export class Forbidden {
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  retry() { this.authorization.refresh().subscribe(() => { const target = this.authorization.landingRoute(); if (target !== '/forbidden') this.router.navigateByUrl(target); }); }
}
