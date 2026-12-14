import { ChangeDetectorRef, Directive, inject } from '@angular/core';
import { FormBuilder, FormGroup } from '@angular/forms';

@Directive()
export abstract class BaseFormDirectives {
  isloading: boolean = false;
  protected readonly fb = inject(FormBuilder);
  form: FormGroup = this.fb.group({});
  abstract onSubmit(): void | Promise<any> | any;
  constructor(protected cdr: ChangeDetectorRef) {}

  updateState(state: boolean) {
    this.isloading = state;
    this.cdr.detectChanges();
    return;
  }

  protected async submit(event?: any) {
    if (this.isloading) {
      return;
    }
    try {
      this.updateState(true);
      if (this.form.valid) {
        await this.onSubmit();
      } else {
        this.form.markAllAsTouched();
      }
    } catch {
      // Lỗi đã được xử lý trong từng form cụ thể
    } finally {
      this.updateState(false);
      if (event && typeof event.done === 'function') {
        event.done();
      }
    }
  }
}
