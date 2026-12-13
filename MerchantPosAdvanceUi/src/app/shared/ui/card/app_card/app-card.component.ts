import { ChangeDetectorRef, Component, EventEmitter, Input, Output } from '@angular/core';
import { NzCardModule } from 'ng-zorro-antd/card';
import { NzGridModule } from 'ng-zorro-antd/grid';
import { NgClass } from '@angular/common';
import { NgIconComponent } from '@ng-icons/core';
import { RouterOutlet } from '@angular/router';
import { EvenEmitter } from '../../../models/event-emitter.model';
@Component({
  selector: 'app-card-component',
  templateUrl: './app-card.component.html',
  imports: [NzCardModule, NgClass, NgIconComponent],
})
export class AppCardComponent {
  @Input() cardIcon?: string = '';
  @Input() isIconDirect?: boolean = false;
  @Input() cardTitle: string = '';
  @Input() cardContent: string = '';
  @Input() customStyle: string = '';
  protected isProcess: boolean = false;

  @Output() onClick = new EventEmitter<EvenEmitter>();

  constructor(protected cdr: ChangeDetectorRef) {}

  protected updateProcess(props: boolean) {
    this.isProcess = props;
    this.cdr.detectChanges();
    console.log('Caapj nhat: ' + this.isProcess);
  }
  protected async runHandle() {
    this.updateProcess(true);
    const done = new Promise<void>((resolve) => {
      this.onClick.emit({ done: resolve });
    });
    await done;
    this.updateProcess(false);
  }
}
