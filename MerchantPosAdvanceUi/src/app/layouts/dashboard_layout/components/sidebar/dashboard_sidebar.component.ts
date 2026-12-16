import { HasPermissionDirective } from '../../../../core/authorization/has-permission.directive';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  EventEmitter,
  OnInit,
  Output,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { NavigationEnd, Router, RouterModule } from '@angular/router';
import { filter } from 'rxjs/operators';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgIcon } from '@ng-icons/core';
import { POS_ADVANCE_NAVIGATION, NavItem } from '../../models/dashboard.navigation';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { SidebarWorkspaceSwitcherComponent } from '../sidebar-workspace-switcher/sidebar-workspace-switcher.component';

@Component({
  selector: 'layout-dashboard-sidebar',
  standalone: true,
  imports: [CommonModule, RouterModule, NgIcon, HasPermissionDirective, SidebarWorkspaceSwitcherComponent],
  templateUrl: './dashboard_sidebar.component.html',
  styleUrls: ['./dashboard_sidebar.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardSidebarComponent implements OnInit {
  private readonly router = inject(Router);
  public readonly authService = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

  @Output() closeRequested = new EventEmitter<void>();

  get permissions() { return PERMISSIONS; }
  readonly authorization = inject(AuthorizationFacade);
  readonly navigationList = this.authorization.visibleNavigation;
  readonly currentRoute = signal<string>('');
  readonly expandedItems = signal<Record<string, boolean>>({
    settlements: true,
    orders: true,
    products: true,
    stores: true,
    staff: true,
  });

  readonly userName = computed(() => this.authService.memberName || 'Chủ Merchant');
  readonly userInitial = computed(() => this.authService.memberNameFirstChar || 'M');

  ngOnInit(): void {
    this.currentRoute.set(this.router.url);
    this.autoExpandActiveRoutes(this.router.url);

    this.router.events
      .pipe(
        filter((event): event is NavigationEnd => event instanceof NavigationEnd),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((event) => {
        const url = event.urlAfterRedirects || event.url;
        this.currentRoute.set(url);
        this.autoExpandActiveRoutes(url);
      });
  }

  private autoExpandActiveRoutes(url: string): void {
    const activeIds: Record<string, boolean> = { ...this.expandedItems() };

    const checkItem = (item: NavItem): boolean => {
      let isChildActive = false;
      if (item.children && item.children.length > 0) {
        for (const child of item.children) {
          if (checkItem(child)) {
            isChildActive = true;
          }
        }
        if (isChildActive) {
          activeIds[item.id] = true;
        }
      } else if (item.route && url.startsWith(item.route)) {
        return true;
      }
      return isChildActive;
    };

    for (const rootItem of this.navigationList()) {
      checkItem(rootItem);
    }

    this.expandedItems.set(activeIds);
  }

  toggleExpand(id: string): void {
    this.expandedItems.update((state) => ({
      ...state,
      [id]: !state[id],
    }));
  }

  isExpanded(id: string): boolean {
    return !!this.expandedItems()[id];
  }

  isRouteActive(route?: string): boolean {
    if (!route) return false;
    const current = this.currentRoute().split('?')[0];
    if (route === '/dashboard/overview') {
      return current === '/dashboard/overview' || current === '/dashboard';
    }
    return current.startsWith(route);
  }

  navigateTo(item: NavItem): void {
    if (item.children && item.children.length > 0) {
      this.toggleExpand(item.id);
    } else if (item.route) {
      this.router.navigate([item.route]);
      this.closeDrawer();
    }
  }

  closeDrawer(): void {
    this.closeRequested.emit();
  }

  logout(): void {
    this.authService.logout();
  }
}
