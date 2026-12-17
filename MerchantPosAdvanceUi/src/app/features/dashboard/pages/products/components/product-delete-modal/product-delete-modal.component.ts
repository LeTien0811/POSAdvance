import { Component, Input, Output, EventEmitter, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { Product } from '../../../../../../shared/interfaces/product.interface';

@Component({
  selector: 'app-product-delete-modal',
  standalone: true,
  imports: [CommonModule, AppModalComponent],
  templateUrl: './product-delete-modal.component.html',
})
export class ProductDeleteModalComponent {
  @Input() isOpen = false;
  private readonly targetName = signal('');
  @Input()
  set expectedName(value: string) {
    if (value !== this.targetName()) this.confirmText.set('');
    this.targetName.set(value);
  }
  get expectedName(): string { return this.targetName(); }
  @Input() isLoading = false;

  @Input()
  set product(p: Product | null | undefined) {
    if (p?.name) {
      this.expectedName = p.name;
    }
  }

  @Output() confirm = new EventEmitter<void>();
  @Output() cancel = new EventEmitter<void>();
  @Output() close = new EventEmitter<void>();

  confirmText = signal('');

  isMatch = computed(() => this.confirmText().trim() === this.targetName().trim() && this.targetName().trim() !== '');

  onInput(event: Event) {
    this.confirmText.set((event.target as HTMLInputElement).value);
  }

  onConfirm() {
    if (this.isMatch() && !this.isLoading) {
      this.confirm.emit();
      this.reset();
    }
  }

  onCancel() {
    this.cancel.emit();
    this.close.emit();
    this.reset();
  }

  private reset() {
    this.confirmText.set('');
  }
}
