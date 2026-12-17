import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { provideIcons } from '@ng-icons/core';
import { describe, expect, it, beforeEach, vi } from 'vitest';
import { WorkspaceHomePage } from './workspace-home.page';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import { APP_ICONS } from '../../../../app.icons';
import { CommandPaletteItem } from '../../../../layouts/dashboard_layout/models/dashboard.navigation';
import { PERMISSIONS } from '../../../../core/authorization/permissions';

describe('WS-PKG-02 — WorkspaceHomePage (/dashboard/workspace)', () => {
  let fixture: ComponentFixture<WorkspaceHomePage>;
  let component: WorkspaceHomePage;

  const ready = signal(true);
  const loading = signal(false);
  const errorMessage = signal<string | null>(null);
  const commands = signal<CommandPaletteItem[]>([]);
  const canFn = vi.fn().mockReturnValue(false);
  const canAccessFn = vi.fn().mockReturnValue(false);
  const refreshFn = vi.fn().mockReturnValue(of(null));

  const isMerchantScope = signal(false);
  const currentStoreName = signal('Chi Nhánh Test E2E 2');
  const contextType = signal<'STORE' | 'MERCHANT' | 'BUSINESS' | 'UNRESOLVED'>('STORE');

  const authStub = {
    isBusiness: signal(false),
    merchantName: signal('Cửa Hàng Test E2E'),
    groupInfo: signal<{ id: string; name: string } | null>(null),
    pendingInvitations: signal([]),
  };

  beforeEach(async () => {
    ready.set(true);
    loading.set(false);
    errorMessage.set(null);
    isMerchantScope.set(false);
    contextType.set('STORE');
    authStub.groupInfo.set(null);
    commands.set([
      {
        id: 'cmd-workspace-home',
        title: 'Không gian làm việc',
        category: 'Không gian làm việc',
        route: '/dashboard/workspace',
        icon: 'matDashboardCustomizeOutline',
        keywords: '',
      },
      {
        id: 'cmd-store-overview',
        title: 'Tổng quan cửa hàng',
        category: 'Tổng quan cửa hàng',
        route: '/dashboard/overview',
        icon: 'heroChartBarMini',
        keywords: '',
      },
    ]);
    canFn.mockReset().mockReturnValue(false);
    canAccessFn.mockReset().mockReturnValue(false);
    refreshFn.mockReset().mockReturnValue(of(null));

    await TestBed.configureTestingModule({
      imports: [WorkspaceHomePage],
      providers: [
        provideRouter([]),
        provideIcons(APP_ICONS),
        {
          provide: AuthorizationFacade,
          useValue: {
            ready,
            loading,
            errorMessage,
            commands,
            can: canFn,
            canAccess: canAccessFn,
            refresh: refreshFn,
          },
        },
        { provide: AuthService, useValue: authStub },
        {
          provide: StoreContextService,
          useValue: {
            isMerchantScope,
            currentStoreName,
            contextType,
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(WorkspaceHomePage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('renders Workspace Home for limited Store Staff excluding workspace-home self-link', () => {
    expect(fixture.nativeElement.textContent).toContain('Không gian làm việc');
    expect(fixture.nativeElement.textContent).toContain('Chi Nhánh Test E2E 2');
    expect(component.quickActions().map((a) => a.route)).toEqual(['/dashboard/overview']);
    expect(component.canAccessWorkQueue()).toBe(false);
  });

  it('uses verified Group scope rather than the legacy business-owner role label', () => {
    authStub.groupInfo.set({ id: 'group-1', name: 'Hệ thống Test' });
    authStub.isBusiness.set(false);
    contextType.set('BUSINESS');
    fixture.detectChanges();
    expect(component.currentWorkspaceTitle()).toBe('Hệ thống Test');
    expect(component.currentWorkspaceScopeBadge()).toBe('Phạm vi Hệ thống');
    expect(fixture.nativeElement.textContent).not.toContain('Chi Nhánh Test E2E 2');
  });

  it('caps quick actions to maximum 8 prioritized items on Desktop even when user has > 8 commands', () => {
    const manyCommands: CommandPaletteItem[] = Array.from({ length: 12 }, (_, i) => ({
      id: `cmd-${i}`,
      title: `Chức năng ${i}`,
      category: `Nhóm ${i % 3}`,
      route: i === 11 ? '/dashboard/orders/create' : `/dashboard/route-${i}`,
      icon: 'heroCubeMini',
      keywords: '',
    }));
    commands.set(manyCommands);
    fixture.detectChanges();

    expect(component.quickActions().length).toBe(8);
    // /dashboard/orders/create có độ ưu tiên cao nhất -> đứng đầu danh sách thao tác nhanh.
    expect(component.quickActions()[0].route).toBe('/dashboard/orders/create');
  });

  it('shows Work Queue link only when WORK_QUEUE permission and route policy are allowed', () => {
    canFn.mockImplementation((code: string) => code === PERMISSIONS.WORKSPACE.WORK_QUEUE);
    canAccessFn.mockReturnValue(true);
    // Tạo lại component để computed đọc mock mới
    fixture = TestBed.createComponent(WorkspaceHomePage);
    component = fixture.componentInstance;
    fixture.detectChanges();

    expect(component.canAccessWorkQueue()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Việc cần xử lý');
  });

  it('renders loading, error with retry, forbidden, and empty states cleanly', () => {
    loading.set(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Đang tải quyền');

    loading.set(false);
    errorMessage.set('Lỗi xác minh');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Lỗi xác minh');
    component.retryAuthorization();
    expect(refreshFn).toHaveBeenCalled();

    errorMessage.set(null);
    ready.set(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Không thể truy cập không gian làm việc');

    ready.set(true);
    commands.set([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Chưa có chức năng nào trong phạm vi này');
  });
});
