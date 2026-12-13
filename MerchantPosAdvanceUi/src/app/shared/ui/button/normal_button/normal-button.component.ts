import { ChangeDetectionStrategy, Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { NzButtonModule } from 'ng-zorro-antd/button';
import { NgIconComponent } from '@ng-icons/core';
import { BaseButtonDirectives } from '../../../directives/base-button.directive';
import { LoadingSpinderComponent } from '../../loading/spiner/loading_spiner.component';

@Component({
  selector: 'component-normal-button',
  templateUrl: './normal-button.component.html',
  imports: [CommonModule, NzButtonModule, NgIconComponent, LoadingSpinderComponent],
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class NormalButtonComponent extends BaseButtonDirectives {
  override updateProcess(props: boolean) {
    super.updateProcess(props);
    this.cdr.detectChanges(); // Thêm cái này nếu markForCheck không "đủ đô"
  }
}
