import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { signal } from '@angular/core';
import { App } from './app';
import { AuthorizationFacade } from './core/authorization/authorization.facade';
import { WorkspaceContextModalService } from './core/authorization/workspace-context-modal.service';
import { AuthService } from './core/services/merchants/auth.service';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        MessageService,
        provideRouter([]),
        // Modal ngữ cảnh ở root inject facade/auth; stub để test không
        // khởi tạo service thật (effect + interval refresh) làm
        // whenStable không bao giờ ổn định.
        { provide: AuthorizationFacade, useValue: { reloadWorkspaceContext: vi.fn(), landingRoute: signal('/') } },
        { provide: WorkspaceContextModalService, useValue: {
          visible: signal(false), error: signal(null), loading: signal(false),
          closeAndReset: vi.fn(),
        } },
        { provide: AuthService, useValue: { logout: vi.fn() } },
      ],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should render router-outlet and p-toast', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('router-outlet')).toBeTruthy();
    expect(compiled.querySelector('p-toast')).toBeTruthy();
  });
});
