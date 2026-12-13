import { Component, Input } from '@angular/core';
import { NormalButtonComponent } from '../../../../../../shared/ui/button/normal_button/normal-button.component';
import { NgIcon } from '@ng-icons/core';
import { CardComponent } from '../../../../../../shared/ui/card/card_component/card.component';
import { DecimalPipe } from '@angular/common';

@Component({
  selector: 'balance-card-component',
  templateUrl: './card.component.html',
  imports: [NormalButtonComponent, NgIcon, CardComponent, DecimalPipe],
})
export class BalanceCardComponent {
  @Input() balance: any;
  handleSend(event: { done: () => void }) {
    console.log('Send button clicked');
    event.done();
  }

  handleRequest(event: { done: () => void }) {
    console.log('Request button clicked');
    event.done();
  }
}
