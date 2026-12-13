import { Component, EventEmitter, inject, Input, Output } from '@angular/core';
import { BaseFormDirectives } from '../../../../../../shared/directives/base-form.directive';
import { FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-authentic-form',
  templateUrl: './authentic_form.component.html',
  imports: [CommonModule, ReactiveFormsModule],
  standalone: true,
})
export class AuthenticFormComponent extends BaseFormDirectives {
  @Input() profile: any;
  // protected authService = inject(AuthService);
  protected messageService = inject(MessageService);
  @Output() submitForm = new EventEmitter<FormGroup>();

  // ngOnInit(): void {
  //   this.init();
  // }

  // private init(): void {
  //   const profile = this.authService.userProfile();
  //   this.form = this.fb.group({
  //     firstName: [profile?.firstName || '', Validators.required],
  //     lastName: [profile?.lastName || '', Validators.required],
  //     organizationsName: ['', Validators.required],
  //     organizationsAddress: ['', Validators.required],
  //     email: [profile?.email || '', [Validators.required, Validators.email]],
  //     numberPhone: ['', [Validators.required, Validators.pattern(/^0[0-9]{9,10}$/)]],
  //     taxCode: [
  //       '',
  //       [Validators.required, Validators.pattern(/^(?:[0-9]{10}(?:-?[0-9]{3})?|[0-9]{12})$/)],
  //     ],
  //   });
  // }

  override onSubmit() {
    this.submitForm.emit(this.form);
  }
}
