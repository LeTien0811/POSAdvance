import { Component, signal } from '@angular/core';
import {routes} from './app.routes';
import { RouterOutlet } from '@angular/router';
import { ToastModule } from 'primeng/toast';


@Component({
  selector: 'app-root',
  imports: [RouterOutlet, ToastModule],
  template: `
    <router-outlet></router-outlet>
    <p-toast position="top-right"></p-toast>
  `
})

export class App {
}
