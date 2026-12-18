import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { PortalStateComponent, PortalStateKind } from '@pos-advance/shared';
import { submitOidcLogout } from '../core/oidc-logout';
import { formatDateTime } from '../core/date-time.util';

/** Mô tả trang trạng thái truy cập khai báo trong route data. */
export interface AccessStateData {
  readonly kind: PortalStateKind;
  readonly title: string;
  readonly description: string;
  /** Mã trạng thái rõ ràng: ACCESS_DENIED, ACCOUNT_LOCKED, ACCOUNT_SUSPENDED... */
  readonly code: string;
}

/**
 * Trang trạng thái truy cập của System Portal, nằm ngoài layout quản trị
 * và ngoài systemAuthGuard nên không kẹt vòng lặp redirect. Dùng cho
 * ACCESS_DENIED, BLOCKED_AUTHORIZATION_CATALOGUE, tài khoản bị khóa/đình
 * chỉ (ACCOUNT_LOCKED/ACCOUNT_SUSPENDED kèm mốc hết hạn từ Backend) và
 * lỗi hệ thống; không hiển thị navigation quản trị cho actor chưa xác minh.
 * HTML/CSS tách file riêng theo chuẩn System Portal.
 */
@Component({
  selector: 'app-system-access-state',
  standalone: true,
  imports: [PortalStateComponent],
  templateUrl: './access-state.component.html',
  styleUrls: ['./access-state.component.css'],
})
export class SystemAccessStateComponent {
  private readonly route = inject(ActivatedRoute);

  readonly state = this.route.snapshot.data as AccessStateData;
  /** Mốc hết hạn đình chỉ do Backend trả qua query param của guard. */
  readonly suspendedUntilText = formatDateTime(
    this.route.snapshot.queryParamMap.get('until'));
  readonly logoutFailed = signal(false);

  get isAccountBlocked(): boolean {
    return this.state.code === 'ACCOUNT_LOCKED'
      || this.state.code === 'ACCOUNT_SUSPENDED';
  }

  get showBootstrapGuide(): boolean {
    return this.state.code === 'UNAUTHENTICATED'
      || this.state.code === 'ACCESS_DENIED'
      || this.state.code === 'BLOCKED_AUTHORIZATION_CATALOGUE';
  }

  login(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  /** Đăng xuất OIDC đầy đủ kết thúc SSO Keycloak, không chỉ xóa phiên BFF. */
  logout(): void {
    this.logoutFailed.set(!submitOidcLogout());
  }

  reload(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/dashboard');
    }
  }
}
