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
    console.log('[BaseForm] submit() called', { isloading: this.isloading, event });
    if (this.isloading) {
      console.log('[BaseForm] isloading is true, returning');
      return;
    }
    try {
      console.log('[BaseForm] updateState(true)');
      this.updateState(true);
      if (this.form.valid) {
        console.log('[BaseForm] form is valid, awaiting onSubmit()');
        await this.onSubmit();
        console.log('[BaseForm] onSubmit() completed successfully');
      } else {
        console.log('[BaseForm] form is invalid');
        this.form.markAllAsTouched();
        console.log('hien thi loi');
      }
    } catch (ex) {
      console.log('[BaseForm] catch block reached! Co loi xay ra', ex);
    } finally {
      console.log('[BaseForm] finally block reached, updateState(false)');
      this.updateState(false);
      if (event && typeof event.done === 'function') {
        console.log('[BaseForm] calling event.done()');
        event.done();
      }
    }
  }
}
