import { Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { NgIcon } from '@ng-icons/core';

/**
 * Component hiển thị màn hình báo lỗi mất kết nối Server (status 0).
 */
@Component({
  selector: 'app-server-error',
  templateUrl: './server-error.component.html',
  imports: [NgIcon],
  standalone: true,
})
export class ServerErrorComponent {
  private readonly router = inject(Router);

  /**
   * Thực hiện reload hoặc thử kết nối lại bằng cách quay lại dashboard.
   */
  retryConnection(): void {
    this.router.navigate(['/dashboard']);
  }
}
