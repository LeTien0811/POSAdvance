import { ChangeDetectorRef, Directive, EventEmitter, Input, Output, signal } from '@angular/core';
import { EvenEmitter } from '../models/event-emitter.model';

@Directive()
export abstract class BaseButtonDirectives {
  isProcess: boolean = false;

  @Input() label: string = '';
  @Input() type: 'primary' | 'default' = 'default';
  @Input() ngIconName?: string;
  @Input() iconPosition?: boolean = false; // false to left true to right
  @Input() isDisabled: boolean = false;
  @Input() customStyle?: string = '';
  @Input() labelStyle?: string = '';

  @Input() size: 'small' | 'medium' | 'large' = 'medium';
  @Input() align: 'left' | 'center' | 'right' = 'center';
  @Input() direction: 'horizontal' | 'vertical' = 'horizontal';

  @Output() onClick = new EventEmitter<EvenEmitter>();

  constructor(protected cdr: ChangeDetectorRef) {}

  get justifyClass() {
    return { left: '!justify-start', center: '!justify-center', right: '!justify-end' }[this.align];
  }

  get directionClass() {
    return this.direction === 'vertical' ? '!flex-col' : '!flex-row';
  }

  get sizeClass() {
    return { small: '!btn-sm', medium: '!btn-md', large: '!btn-lg' }[this.size];
  }

  get buttonType() {
    return { primary: 'bg-greyScale-0', default: 'bg-primary-200 text-greyScale-0!' }[this.type];
  }

  get customStyleClass(): string {
    // 1. Khởi tạo cơ bản
    let base = '';

    // 2. Nếu người dùng không nhập customStyle, tự áp dụng style mặc định
    if (!this.customStyle || this.customStyle.trim().length === 0) {
      return this.buttonType;
    } else {
      // Nếu có customStyle, dùng của người dùng
      base += ` ${this.customStyle}`;
    }

    // 3. Trạng thái isDisabled áp dụng sau cùng (để đảm bảo ghi đè)
    if (this.isDisabled) {
      base += ' !blur-[1px] !cursor-not-allowed';
    }

    return base;
  }

  protected updateProcess(props: boolean) {
    this.isProcess = props;
    this.cdr.detectChanges();
    console.log('Caapj nhat: ' + this.isProcess);
  }

  async RunHandle(event?: Event) {
    if (event) {
      event.preventDefault();
      event.stopPropagation();
    }
    if (!this.onClick.observed) {
      this.onClick.emit({ done: () => {} });
      return;
    }

    this.updateProcess(true);

    const done = new Promise<void>((resolve) => {
      this.onClick.emit({ done: resolve });
    });

    await done;
    this.updateProcess(false);
  }
}
