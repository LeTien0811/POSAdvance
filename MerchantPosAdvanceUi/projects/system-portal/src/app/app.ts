import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ToastModule } from 'primeng/toast';

/** Gốc ứng dụng System Portal: chỉ điều phối routing và thông báo. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, ToastModule],
  template: `
    <router-outlet></router-outlet>
    <p-toast position="top-right"></p-toast>
  `,
})
export class App {}
