import { Component } from '@angular/core';
import { NormalButtonComponent } from '../../../../../../shared/ui/button/normal_button/normal-button.component';
import { NgIcon } from '@ng-icons/core';
import { CardComponent } from '../../../../../../shared/ui/card/card_component/card.component';
import { BankCardComponent } from '../../../../../../shared/ui/card/bank_card/bank_card.component';

@Component({
  selector: 'credit-card-component',
  templateUrl: './card.component.html',
  imports: [NormalButtonComponent, NgIcon, CardComponent, BankCardComponent]
})
export class CreditCardComponent {
  handleSend(event: { done: () => void }) {
    console.log('Send button clicked');
    event.done();
  }
}
