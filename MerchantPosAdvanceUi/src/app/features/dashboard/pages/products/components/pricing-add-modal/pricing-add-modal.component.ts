import { Component, Input, Output, EventEmitter, signal, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AppModalComponent } from '../../../../../../shared/components/app-modal/app-modal.component';
import { SearchSelectComponent } from '../../../../../../shared/components/search-select/search-select.component';
import { PriceType } from '../../../../../../shared/interfaces/pricing.interface';

@Component({
  selector: 'app-pricing-add-modal',
  standalone: true,
  imports: [CommonModule, FormsModule, AppModalComponent, SearchSelectComponent],
  templateUrl: './pricing-add-modal.component.html',
})
export class PricingAddModalComponent implements OnInit {
  @Input() isOpen = false;
  @Input() variants: any[] = [];
  @Output() save = new EventEmitter<{ variantId: string; request: any }>();
  @Output() cancel = new EventEmitter<void>();

  PriceType = PriceType;

  formData = signal({
    variantId: '',
    retailPrice: 0,
    priceType: 'REGULAR',
    effectiveDate: '',
    endDate: '',
  });

  ngOnInit() {
    this.resetForm();
  }

  private getCurrentDateTimeLocal(): string {
    const now = new Date();
    now.setMinutes(now.getMinutes() - now.getTimezoneOffset());
    return now.toISOString().slice(0, 16);
  }

  isValid() {
    const data = this.formData();
    if (!data.variantId || data.retailPrice < 0 || !data.effectiveDate) {
      return false;
    }
    if (data.priceType === 'PROMO' && !data.endDate) {
      return false;
    }
    return true;
  }

  updateVariantId(id: string) {
    this.formData.update((v) => ({ ...v, variantId: id }));
  }

  onSave() {
    if (this.isValid()) {
      const data = this.formData();
      const formattedEffectiveDate =
        data.effectiveDate.length === 16 ? data.effectiveDate + ':00' : data.effectiveDate;
      const formattedEndDate =
        data.priceType === 'PROMO' && data.endDate
          ? data.endDate.length === 16
            ? data.endDate + ':00'
            : data.endDate
          : null;

      const request = {
        retailPrice: data.retailPrice,
        priceType: data.priceType,
        effectiveDate: formattedEffectiveDate,
        endDate: formattedEndDate,
      };

      this.save.emit({ variantId: data.variantId, request });
      this.resetForm();
    }
  }

  onCancel() {
    this.cancel.emit();
    this.resetForm();
  }

  private resetForm() {
    this.formData.set({
      variantId: '',
      retailPrice: 0,
      priceType: 'REGULAR',
      effectiveDate: this.getCurrentDateTimeLocal(),
      endDate: '',
    });
  }
}
