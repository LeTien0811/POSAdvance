import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HasPermissionDirective } from './has-permission.directive';
import { AuthzContextService } from './authz-context.service';
import { AuthorizationFacade } from './authorization.facade';

@Component({
  standalone: true,
  imports: [HasPermissionDirective],
  template: `<button *hasPermission="'ORDER_READ'">Đơn hàng</button>`,
})
class HostComponent {}

describe('HasPermissionDirective (WC-04)', () => {
  it('có quyền -> mất quyền -> có lại, không nhân bản nút', async () => {
    const allowed = signal(true);
    await TestBed.configureTestingModule({
      imports: [HostComponent],
      providers: [
        { provide: AuthorizationFacade, useValue: {} },
        {
          provide: AuthzContextService,
          useValue: {
            can: () => allowed(),
            canAll: () => allowed(),
            canAny: () => allowed(),
            canAccess: () => allowed(),
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('button').length).toBe(1);

    allowed.set(false);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('button').length).toBe(0);

    allowed.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('button').length).toBe(1);
  });
});
