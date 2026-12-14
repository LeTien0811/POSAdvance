import { HasPermissionDirective } from '../../../../core/authorization/has-permission.directive';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  EventEmitter,
  HostListener,
  OnInit,
  Output,
  computed,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { NavigationEnd, Router, RouterModule } from '@angular/router';
import { filter } from 'rxjs/operators';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgIcon } from '@ng-icons/core';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import { StoreResponse } from '../../../../core/services/merchants/store-management.service';
import {
  CommandPaletteItem,
  DASHBOARD_QUICK_COMMANDS,
  policyForRoute,
  resolveBreadcrumbsFromNav,
} from '../../models/dashboard.navigation';
import { NotificationItem } from '../../models/dashboard.fixtures';

import { WorkspaceDirectoryComponent } from '../../../../shared/components/workspace-directory/workspace-directory.component';
import { DialogModule } from 'primeng/dialog';

export interface SearchFilterTab {
  id: string;
  label: string;
  match: (item: CommandPaletteItem) => boolean;
}

export interface CommandPaletteGroup {
  category: string;
  items: {
    command: CommandPaletteItem;
    globalIndex: number;
  }[];
}

/**
 * Hàm loại bỏ dấu tiếng Việt để tìm kiếm không dấu / có dấu linh hoạt và chính xác
 */
function normalizeVietnamese(str: string): string {
  return str
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase();
}

@Component({
  selector: 'layout-dashboard-nav',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, NgIcon, HasPermissionDirective, DialogModule, WorkspaceDirectoryComponent],
  templateUrl: './dashboard_nav.component.html',
  styleUrls: ['./dashboard_nav.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'block w-full relative z-40',
    '[class.search-modal-open]': 'showSearchModal()',
    '[class.notifications-open]': 'showNotifications()',
  },
})
export class DashboardNavComponent implements OnInit {
  private readonly router = inject(Router);
  readonly authorization = inject(AuthorizationFacade);
  get permissions() {
    return PERMISSIONS;
  }
  public readonly authService = inject(AuthService);
  public readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly elementRef = inject(ElementRef);

  @Output() closeRequested = new EventEmitter<void>();

  readonly searchInputField = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  readonly showWorkspaceModal = signal<boolean>(false);
  readonly showSearchModal = signal<boolean>(false);
  readonly showNotifications = signal<boolean>(false);
  readonly showProfileMenu = signal<boolean>(false);
  readonly showStoreDropdown = signal<boolean>(false);
  readonly searchQuery = signal<string>('');
  readonly activeModule = signal<string>('Bảng điều khiển');
  readonly activeTitle = signal<string>('Tổng quan tài chính');

  readonly selectedTab = signal<string>('ALL');
  readonly selectedIndex = signal<number>(0);
  readonly isDarkMode = signal<boolean>(false);

  readonly userName = computed(() => this.authService.memberName);
  readonly userInitial = computed(() => this.authService.memberNameFirstChar);

  // Fixture thông báo mẫu (Demo Fixtures theo FINPOS UI Clean Architecture Section 5)
  readonly notifications = signal<NotificationItem[]>([]);
  readonly unreadCount = computed(() => this.notifications().filter((n) => !n.isRead).length);

  // Danh mục Command Palette được dẫn xuất tự động từ Single Source of Truth: dashboard.navigation.ts
  private readonly quickCommands = this.authorization.commands;

  readonly filterTabs: SearchFilterTab[] = [
    { id: 'ALL', label: 'Tất cả', match: () => true },
    {
      id: 'PRODUCTS',
      label: 'Sản phẩm',
      match: (item) =>
        item.category === 'Sản phẩm' ||
        item.route.includes('/products/categories') ||
        item.route.includes('/products/list') ||
        item.route.includes('/products/templates'),
    },
    {
      id: 'INVENTORY',
      label: 'Kho hàng',
      match: (item) =>
        item.category === 'Kho Hàng' ||
        item.route.includes('import-reports') ||
        item.route.includes('inventory'),
    },
    {
      id: 'ORDERS',
      label: 'Đơn hàng & POS',
      match: (item) => item.category === 'Đơn Hàng' || item.route.includes('/orders'),
    },
    {
      id: 'FINANCE',
      label: 'Tài chính & Sổ quỹ',
      match: (item) =>
        item.category === 'Tài Chính & Kế Toán' ||
        item.category === 'Lịch sử giao dịch POS' ||
        item.category === 'Tổng quan' ||
        item.route.includes('/settlements') ||
        item.route.includes('/transactions') ||
        item.route.includes('/overview'),
    },
    {
      id: 'STORES_STAFF',
      label: 'Điểm bán & Nhân sự',
      match: (item) =>
        item.category === 'Cửa hàng & Chi nhánh' ||
        item.category === 'Nhân sự & Phân quyền' ||
        item.route.includes('/stores') ||
        item.route.includes('/staff'),
    },
    {
      id: 'SETTINGS',
      label: 'Cài đặt',
      match: (item) =>
        item.category === 'Cài đặt hồ sơ doanh nghiệp' || item.route.includes('/merchant_settings'),
    },
  ];

  readonly filteredCommands = computed(() => {
    const rawQuery = this.searchQuery().trim();
    const qNorm = normalizeVietnamese(rawQuery);
    const activeTabId = this.selectedTab();
    const tabDef = this.filterTabs.find((t) => t.id === activeTabId);

    return this.quickCommands().filter((item) => {
      // 1. Phân loại theo tab danh mục nếu khác ALL
      if (tabDef && tabDef.id !== 'ALL' && !tabDef.match(item)) {
        return false;
      }
      // 2. Lọc theo từ khóa tìm kiếm (hỗ trợ cả tiếng Việt có dấu và không dấu)
      if (!rawQuery) {
        return true;
      }
      const titleNorm = normalizeVietnamese(item.title);
      const catNorm = normalizeVietnamese(item.category);
      const kwNorm = normalizeVietnamese(item.keywords);

      return (
        titleNorm.includes(qNorm) ||
        catNorm.includes(qNorm) ||
        kwNorm.includes(qNorm) ||
        item.route.toLowerCase().includes(qNorm)
      );
    });
  });

  readonly groupedCommands = computed<CommandPaletteGroup[]>(() => {
    const items = this.filteredCommands();
    const map = new Map<string, { command: CommandPaletteItem; globalIndex: number }[]>();

    items.forEach((cmd, idx) => {
      const cat = cmd.category || 'Chức năng hệ thống';
      if (!map.has(cat)) {
        map.set(cat, []);
      }
      map.get(cat)!.push({ command: cmd, globalIndex: idx });
    });

    return Array.from(map.entries()).map(([category, items]) => ({
      category,
      items,
    }));
  });

  constructor() {
    effect(() => {
      const _ = this.storeContext.contextType?.();
      this.updateBreadcrumbs(this.router.url);
    });
  }

  ngOnInit(): void {
    if (typeof document !== 'undefined') {
      try {
        const savedTheme = localStorage.getItem('finpos-theme');
        const isDark = savedTheme === 'dark' || (!savedTheme && document.documentElement.classList.contains('dark'));
        if (isDark) {
          document.documentElement.classList.add('dark');
          this.isDarkMode.set(true);
        } else {
          document.documentElement.classList.remove('dark');
          this.isDarkMode.set(false);
        }
      } catch {}
    }

    this.updateBreadcrumbs(this.router.url);

    this.router.events
      .pipe(
        filter((event): event is NavigationEnd => event instanceof NavigationEnd),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((event) => {
        this.updateBreadcrumbs(event.urlAfterRedirects || event.url);
      });
  }

  toggleTheme(): void {
    if (typeof document !== 'undefined') {
      const isDark = document.documentElement.classList.toggle('dark');
      this.isDarkMode.set(isDark);
      try {
        localStorage.setItem('finpos-theme', isDark ? 'dark' : 'light');
      } catch {}
    }
  }

  /**
   * Tra cứu Breadcrumb từ Single Source of Truth Navigation thay vì hardcode if-else
   */
  private updateBreadcrumbs(url: string): void {
    const { module, title } = resolveBreadcrumbsFromNav(
      url,
      undefined,
      this.storeContext.contextType?.(),
    );
    this.activeModule.set(module);
    this.activeTitle.set(title);
  }

  toggleSidebar(): void {
    this.closeRequested.emit();
  }

  toggleStoreDropdown(event: MouseEvent): void {
    event.stopPropagation();
    this.showNotifications.set(false);
    this.showProfileMenu.set(false);
    this.showStoreDropdown.update((open) => !open);
  }

  openWorkspaceDirectory(): void {
    this.showWorkspaceModal.set(true);
    this.showStoreDropdown.set(false);
  }

  closeWorkspaceDirectory(): void {
    this.showWorkspaceModal.set(false);
  }

  returnToGroupSpace(): void {
    this.showWorkspaceModal.set(false);
    this.showStoreDropdown.set(false);
    this.authService.enterGroupSpace?.();
    this.authorization.invalidate();
    void this.router.navigateByUrl('/workspace-start');
  }

  switchMerchant(merchantId: string | null): void {
    if (!merchantId) return;
    this.authorization.activateWorkspace(merchantId).subscribe((snapshot) => {
      if (snapshot) {
        void this.router.navigateByUrl(this.authorization.landingRoute());
      }
    });
  }

  onSelectStore(store: StoreResponse): void {
    const currentUrl = this.router.url;
    this.authorization.invalidate?.();
    this.storeContext.setCurrentStore(store);
    this.showStoreDropdown.set(false);
    this.syncRouteToActiveContext(currentUrl, 'STORE');
  }

  onSelectMerchantScope(): void {
    const currentUrl = this.router.url;
    this.authorization.invalidate?.();
    this.storeContext.selectMerchantScope();
    this.showStoreDropdown.set(false);
    this.syncRouteToActiveContext(currentUrl, 'MERCHANT');
  }

  private syncRouteToActiveContext(currentUrl: string, targetContext: 'STORE' | 'MERCHANT'): void {
    if (currentUrl.startsWith('/dashboard/') && policyForRoute(currentUrl, targetContext).unsupported) {
      void this.router.navigateByUrl('/dashboard');
    }
    const loader = this.authorization.refresh?.() ?? this.authorization.ensureLoaded?.();
    loader?.subscribe((snapshot) => {
      if (!snapshot) return;
      const contextType = this.storeContext.contextType?.() ?? targetContext;
      if (!this.authorization.canAccess(policyForRoute(this.router.url, contextType))) {
        const target = this.authorization.landingRoute();
        if (target && target !== '/forbidden') {
          void this.router.navigateByUrl(target);
        }
      }
    });
  }

  isCurrentStore(store: StoreResponse): boolean {
    const activeId = this.storeContext.currentStoreId();
    return !!activeId && (store.storeId || store.id) === activeId;
  }

  toggleNotifications(event: MouseEvent): void {
    event.stopPropagation();
    this.showProfileMenu.set(false);
    this.showStoreDropdown.set(false);
    this.showNotifications.update((open) => !open);
  }

  toggleProfileMenu(event: MouseEvent): void {
    event.stopPropagation();
    this.showNotifications.set(false);
    this.showStoreDropdown.set(false);
    this.showProfileMenu.update((open) => !open);
  }

  markAllAsRead(): void {
    this.notifications.update((list) => list.map((n) => ({ ...n, isRead: true })));
  }

  openSearch(): void {
    this.showSearchModal.set(true);
    this.showNotifications.set(false);
    this.showProfileMenu.set(false);
    this.showStoreDropdown.set(false);
    this.searchQuery.set('');
    this.selectedTab.set('ALL');
    this.selectedIndex.set(0);

    setTimeout(() => {
      this.searchInputField()?.nativeElement.focus();
    }, 50);
  }

  closeSearch(): void {
    this.showSearchModal.set(false);
    this.searchQuery.set('');
    this.selectedTab.set('ALL');
    this.selectedIndex.set(0);
  }

  onSearchChange(value: string): void {
    this.searchQuery.set(value);
    this.selectedIndex.set(0);
  }

  setFilterTab(tabId: string): void {
    this.selectedTab.set(tabId);
    this.selectedIndex.set(0);
  }

  selectCommand(item: CommandPaletteItem): void {
    this.closeSearch();
    this.router.navigate([item.route]);
  }

  logout(): void {
    this.showProfileMenu.set(false);
    this.showStoreDropdown.set(false);
    this.authService.logout();
  }

  private scrollToSelectedItem(): void {
    setTimeout(() => {
      const activeEl = this.elementRef.nativeElement.querySelector('.command-item-active');
      if (activeEl) {
        activeEl.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
      }
    }, 10);
  }

  @HostListener('document:keydown', ['$event'])
  handleKeyboardShortcut(event: KeyboardEvent): void {
    // Ctrl + K hoặc Cmd + K mở/đóng Quick Search
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
      event.preventDefault();
      if (this.showSearchModal()) {
        this.closeSearch();
      } else {
        this.openSearch();
      }
      return;
    }

    // Khi Modal tìm kiếm đang mở, điều hướng bàn phím chuyên biệt
    if (this.showSearchModal()) {
      if (event.key === 'Escape') {
        event.preventDefault();
        this.closeSearch();
        return;
      }

      if (event.key === 'ArrowDown') {
        event.preventDefault();
        const total = this.filteredCommands().length;
        if (total > 0) {
          this.selectedIndex.update((i) => (i + 1) % total);
          this.scrollToSelectedItem();
        }
        return;
      }

      if (event.key === 'ArrowUp') {
        event.preventDefault();
        const total = this.filteredCommands().length;
        if (total > 0) {
          this.selectedIndex.update((i) => (i - 1 + total) % total);
          this.scrollToSelectedItem();
        }
        return;
      }

      if (event.key === 'Enter') {
        event.preventDefault();
        const items = this.filteredCommands();
        const cur = this.selectedIndex();
        if (items.length > 0 && cur >= 0 && cur < items.length) {
          this.selectCommand(items[cur]);
        }
        return;
      }
    } else {
      // Khi modal không mở, phím Escape đóng các dropdowns khác
      if (event.key === 'Escape') {
        this.showNotifications.set(false);
        this.showProfileMenu.set(false);
        this.showStoreDropdown.set(false);
      }
    }
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    const clickedInside = this.elementRef.nativeElement.contains(event.target);
    if (!clickedInside) {
      this.showNotifications.set(false);
      this.showProfileMenu.set(false);
      this.showStoreDropdown.set(false);
    }
  }
}
