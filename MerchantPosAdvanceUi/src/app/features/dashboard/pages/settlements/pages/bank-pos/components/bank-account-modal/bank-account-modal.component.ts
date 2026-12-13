import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { SelectModule } from 'primeng/select';
import { InputTextModule } from 'primeng/inputtext';
import { ButtonModule } from 'primeng/button';
import { VIETNAM_BANKS } from '../../../../../../../../shared/constants/banks.constant';
import { BankAccountPayload } from '../../../../../../../../shared/interfaces/bank-post.interface';

@Component({
  selector: 'app-bank-account-modal',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    DialogModule,
    SelectModule,
    InputTextModule,
    ButtonModule,
  ],
  templateUrl: './bank-account-modal.component.html',
})
export class BankAccountModalComponent {
  @Input() isOpen = false;
  @Input() isLoading = false;

  @Output() close = new EventEmitter<void>();
  @Output() save = new EventEmitter<BankAccountPayload>();

  form: FormGroup;

  banks = VIETNAM_BANKS;

  constructor(private fb: FormBuilder) {
    this.form = this.fb.group({
      bankCode: ['', Validators.required],
      bankAccountNumber: ['', [Validators.required, Validators.pattern('^[0-9]+$')]],
    });
  }

  onHide() {
    this.form.reset();
    this.close.emit();
  }

  onSubmit() {
    if (this.form.valid) {
      this.save.emit(this.form.value);
    } else {
      this.form.markAllAsTouched();
    }
  }
}
