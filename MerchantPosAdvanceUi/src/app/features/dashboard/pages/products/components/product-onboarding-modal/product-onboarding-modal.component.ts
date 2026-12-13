import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { DialogModule } from 'primeng/dialog';
import { ButtonModule } from 'primeng/button';

@Component({
  selector: 'app-product-onboarding-modal',
  standalone: true,
  imports: [CommonModule, DialogModule, ButtonModule],
  templateUrl: './product-onboarding-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProductOnboardingModalComponent {
  @Input() visible = false;
  @Input() isSkipping = false;

  @Output() visibleChange = new EventEmitter<boolean>();
  @Output() useTemplate = new EventEmitter<void>();
  @Output() createManual = new EventEmitter<void>();
  @Output() skip = new EventEmitter<void>();
  @Output() close = new EventEmitter<void>();

  onClose(): void {
    this.visible = false;
    this.visibleChange.emit(false);
    this.close.emit();
  }

  onUseTemplate(): void {
    this.useTemplate.emit();
  }

  onCreateManual(): void {
    this.createManual.emit();
  }

  onSkip(): void {
    this.skip.emit();
  }
}

