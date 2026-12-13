import { ChangeDetectorRef, Directive, EventEmitter, Input, Output } from "@angular/core";
import { EvenEmitter } from "../models/event-emitter.model";
import { FormControl } from '@angular/forms';

@Directive()
export abstract class BaseFieldDirectives {
    @Input() label: string = "Field";
    @Input() iconProps: string | null = null;
    @Input() isDisable?: boolean = false;
    @Input() control!: FormControl;
    @Input() type: 'primary' | 'default' = 'default';
    @Input() customStyle?: string = "";

    get isInvalid(): boolean {
        return !!(this.control && this.control.invalid && (this.control.dirty || this.control.touched));
    }

    get errorMessage(): string | null {
        if (!this.isInvalid) return null;
        // Tái sử dụng logic trả về lỗi ở đây
        return this.control.hasError('required') ? 'Trường này không để trống' : 'Dữ liệu sai';
    }
}