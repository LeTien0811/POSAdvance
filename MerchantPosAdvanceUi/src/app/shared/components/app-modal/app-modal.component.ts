import {
  Component,
  Input,
  Output,
  EventEmitter,
  ElementRef,
  ViewChild,
  AfterViewInit,
} from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-modal',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './app-modal.component.html',
  styles: [
    `
      dialog {
        /* Trên mọi lớp loading/splash toàn trang khi guard kẹt lúc F5;
           showModal còn đưa dialog vào top layer của trình duyệt. */
        z-index: 2147483647;
      }
      dialog::backdrop {
        background-color: rgba(13, 13, 18, 0.5); /* greyScale-900 with opacity */
      }
    `,
  ],
})
export class AppModalComponent implements AfterViewInit {
  private _isOpen = false;

  @Input() title: string = '';
  @Input()
  set isOpen(value: boolean) {
    this._isOpen = value;
    this.syncModalState();
  }
  get isOpen(): boolean {
    return this._isOpen;
  }

  @Output() closed = new EventEmitter<void>();
  @ViewChild('modal') modal?: ElementRef<HTMLDialogElement>;

  ngAfterViewInit(): void {
    this.syncModalState();
  }

  private syncModalState(): void {
    if (!this.modal?.nativeElement) return;
    const dialog = this.modal.nativeElement;
    if (this._isOpen) {
      if (!dialog.open) {
        dialog.showModal();
      }
    } else {
      if (dialog.open) {
        dialog.close();
      }
    }
  }

  close(): void {
    if (this.modal?.nativeElement?.open) {
      this.modal.nativeElement.close();
    }
    this.closed.emit();
  }
}
