import { Component, Input } from '@angular/core';

@Component({
  selector: 'bank-card-component',
  templateUrl: './bank_card.component.html',
  standalone: true,
})
export class BankCardComponent {
  @Input() cardNumber = '1234 5678 9012 3456';
  @Input() cardHolder = 'Nguyen Van A';
  @Input() bankName = 'Fintech Bank';
  @Input() accentColor = '#191B23';
  @Input() accentText = '#FFFFFF';
  @Input() showFullNumber = false;

  get maskedCardNumber(): string {
    const digits = this.cardNumber.replace(/\D/g, '');
    if (digits.length <= 4) return digits;
    const last4 = digits.slice(-4);
    return `•••• •••• •••• ${last4}`;
  }

  get displayCardNumber(): string {
    return this.showFullNumber ? this.cardNumber : this.maskedCardNumber;
  }
}