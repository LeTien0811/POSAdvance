import { ChangeDetectionStrategy, Component, Input, Output } from '@angular/core';
import { BaseButtonDirectives } from '../../../../directives/base-button.directive';
import { CommonModule } from '@angular/common';
import { NzButtonModule } from 'ng-zorro-antd/button';
import { NgIcon, NgIconComponent, provideIcons } from '@ng-icons/core';
import { matArrowBackIosNewOutline, matArrowForwardIosOutline } from '@ng-icons/material-icons/outline';

@Component({
  selector: 'button-springy-component',
  templateUrl: './button.component.html',
  imports: [CommonModule, NzButtonModule, NgIconComponent, NgIcon],
  viewProviders: [
    provideIcons({
      matArrowBackIosNewOutline,
      matArrowForwardIosOutline
    })
  ],
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SpringyButtonComponent extends BaseButtonDirectives {
  @Input() isScale: boolean = false;
}
