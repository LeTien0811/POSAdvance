import {
  ChangeDetectionStrategy, Component, computed, effect, input, output, signal,
} from '@angular/core';
import {
  PosCartView, PosCustomerDetails, PosCustomerLookup, PosPayment, PosPaymentMethod,
} from '../pos-cart.types';
import { PAYMENT_LABEL, PaymentInput, minorText, minorUnits, validatePosPayments } from '../pos-payment';
import { formatPosPrice } from './pos-product-card.component';

export interface PosCompletedSale {
  orderId: string;
  orderCode?: string;
  payments?: readonly PosPayment[];
}

@Component({
  selector: 'app-pos-checkout',
  standalone: true,
  templateUrl: './pos-checkout.component.html',
  styleUrl: './pos-checkout.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PosCheckoutComponent {
  readonly cart = input<PosCartView | null>(null);
  readonly busy = input(false);
  readonly blocked = input(false);
  readonly remaining = input<number | null>(null);
  readonly error = input<string | null>(null);
  readonly unknown = input(false);
  readonly canReplay = input(false);
  readonly canReleaseUnknown = input(false);
  readonly success = input<PosCompletedSale | null>(null);
  readonly lookup = input<PosCustomerLookup | null>(null);
  readonly customerName = input<string | null>(null);
  readonly customerError = input<string | null>(null);
  readonly checkout = output<readonly PosPayment[]>();
  readonly freeze = output<void>();
  readonly unfreeze = output<void>();
  readonly verify = output<void>();
  readonly replay = output<void>();
  readonly newSale = output<void>();
  readonly lookupCustomer = output<PosCustomerDetails>();
  readonly attachExisting = output<void>();
  readonly createCustomer = output<void>();
  readonly forgetLookup = output<void>();
  readonly removeCustomer = output<void>();

  readonly name = signal('');
  readonly phone = signal('');
  readonly rows = signal<PaymentInput[]>([]);
  readonly tender = signal('');
  readonly methods = Object.keys(PAYMENT_LABEL) as PosPaymentMethod[];
  readonly label = PAYMENT_LABEL;
  readonly frozen = computed(() => this.cart()?.status === 'FROZEN');
  readonly total = computed(() => this.cart()?.totals?.payableTotal);
  readonly hasCash = computed(() => this.rows().some(row => row.method === 'CASH'));
  readonly paymentError = computed(() => {
    const value = this.validation();
    return 'error' in value ? value.error : null;
  });
  readonly zero = computed(() => this.total() === 0);
  readonly evidenceKey = computed(() => {
    const cart = this.cart();
    return cart ? `${cart.id}:${cart.preparationId ?? ''}:${cart.status}` : '';
  });
  readonly validation = computed(() => validatePosPayments(
    this.total() ?? -1, this.rows(), this.cart()?.customerId ?? null,
  ));
  readonly tenderShort = computed(() => {
    const cash = this.rows().find(row => row.method === 'CASH');
    if (!cash || !this.tender().trim()) return false;
    const given = minorUnits(this.tender());
    const due = minorUnits(cash.amount);
    return given === null || due === null || given < due;
  });
  readonly change = computed(() => {
    const cash = this.rows().find(row => row.method === 'CASH');
    const due = cash ? minorUnits(cash.amount) : null;
    const tender = minorUnits(this.tender());
    return tender !== null && due !== null && tender >= due ? Number(minorText(tender - due)) : null;
  });

  constructor() {
    effect(() => {
      const evidence = this.evidenceKey();
      const total = this.total();
      if (evidence && this.frozen() && total !== undefined && total > 0) {
        this.rows.set([{ method: 'CASH', amount: String(total), reference: '' }]);
      } else this.rows.set([]);
      this.tender.set('');
    });
    const cartId = computed(() => this.cart()?.id ?? '');
    effect(() => {
      cartId();
      this.name.set('');
      this.phone.set('');
    });
  }

  amount(amount: number): string {
    return formatPosPrice(amount, 'VND');
  }

  setCustomer(field: 'name' | 'phone', value: string): void {
    this[field].set(value);
    this.forgetLookup.emit();
  }

  search(event: Event): void {
    event.preventDefault();
    if (!this.busy() && this.name().trim() && this.phone().trim()) {
      this.lookupCustomer.emit({ name: this.name().trim(), phone: this.phone().trim() });
    }
  }

  editRow(index: number, field: keyof PaymentInput, event: Event): void {
    const value = (event.target as HTMLInputElement | HTMLSelectElement).value;
    this.rows.update(rows => rows.map((row, i) => i === index
      ? { ...row, [field]: value, ...(field === 'method' ? { reference: '' } : {}) } : row));
    if (field === 'method') this.tender.set('');
  }

  addRow(): void {
    if (this.rows().length !== 1) return;
    const method = this.methods.find(method => method !== this.rows()[0].method)!;
    this.rows.update(rows => [...rows, { method, amount: '', reference: '' }]);
  }

  removeRow(index: number): void {
    this.rows.update(rows => rows.filter((_, i) => index !== i));
    this.tender.set('');
  }

  submit(event: Event): void {
    event.preventDefault();
    const validation = this.validation();
    if (!this.busy() && !this.unknown() && !this.tenderShort() && this.remaining()
      && 'payments' in validation) this.checkout.emit(validation.payments);
  }

  text(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
