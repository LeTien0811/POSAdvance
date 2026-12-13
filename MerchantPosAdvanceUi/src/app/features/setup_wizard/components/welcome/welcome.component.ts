import { Component, input } from '@angular/core';
import { NgIcon } from '@ng-icons/core';

@Component({
  selector: 'app-welcome-component',
  templateUrl: 'welcome.component.html',
  imports: [NgIcon],
  standalone: true,
})
export class WelcomeComponent {
  activateCallback = input.required<Function>();
  setActiveView = input.required<Function>();
}
