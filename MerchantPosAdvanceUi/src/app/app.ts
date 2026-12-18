import { Component, signal } from '@angular/core';
import {routes} from './app.routes';
import { RouterOutlet } from '@angular/router';
import { ToastModule } from 'primeng/toast';
import { WorkspaceContextModalComponent } from './shared/components/workspace-context-modal/workspace-context-modal.component';


@Component({
  selector: 'app-root',
  imports: [RouterOutlet, ToastModule, WorkspaceContextModalComponent],
  template: `
    <router-outlet></router-outlet>
    <p-toast position="top-right"></p-toast>
    <!-- WC-03: modal ở root để hiện cả khi guard lỗi REVOKED lúc F5. -->
    <app-workspace-context-modal />
  `
})

export class App {
}
