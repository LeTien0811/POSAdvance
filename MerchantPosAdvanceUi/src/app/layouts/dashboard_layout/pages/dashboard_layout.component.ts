import { AuthService } from '../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../core/services/merchants/store-context.service';
import { policyForRoute } from '../models/dashboard.navigation';
import { Router, NavigationEnd } from '@angular/router';
import { effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map, startWith } from 'rxjs';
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
  private readonly routeUrl = toSignal(this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(e => (e as NavigationEnd).urlAfterRedirects), startWith(this.router.url)));
  constructor() {
    effect(() => {
      const url = this.routeUrl() ?? '';
      if (this.auth.isBusiness()) return;
      if (this.authorization.loading() || this.router.currentNavigation()) return;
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
