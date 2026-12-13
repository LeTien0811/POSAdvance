import { Component, inject } from '@angular/core';
import { NgIcon } from '@ng-icons/core';
import { CardComponent } from '../../../../../../shared/ui/card/card_component/card.component';
import { SplitButtonModule } from 'primeng/splitbutton';
import { MenuItem, MessageService } from 'primeng/api';
import { TabsModule } from 'primeng/tabs';

@Component({
  selector: 'recent-transactions-card-component',
  templateUrl: './card.component.html',
  imports: [ NgIcon, CardComponent, SplitButtonModule, TabsModule],
})
export class RecentTransactionsCardComponent {
  private messageService = inject(MessageService);
  items: MenuItem[];

  constructor() {
    this.items = [
      {
        label: 'Update',
        command: () => {
          this.update();
        },
      },
      {
        label: 'Delete',
        command: () => {
          this.delete();
        },
      },
      { label: 'Angular.dev', url: 'https://angular.dev' },
      { separator: true },
      { label: 'Upload', routerLink: ['/fileupload'] },
    ];
  }

  save(severity: string) {
    this.messageService.add({ severity: severity, summary: 'Success', detail: 'Data Saved' });
  }

  update() {
    this.messageService.add({ severity: 'success', summary: 'Success', detail: 'Data Updated' });
  }

  delete() {
    this.messageService.add({ severity: 'success', summary: 'Success', detail: 'Data Deleted' });
  }
}
